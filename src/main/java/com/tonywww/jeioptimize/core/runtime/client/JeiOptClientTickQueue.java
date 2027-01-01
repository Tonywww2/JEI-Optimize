package com.tonywww.jeioptimize.core.runtime.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;

import java.util.ArrayDeque;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

public final class JeiOptClientTickQueue {
    private static final Object LOCK = new Object();
    private static final Queue<Work> WORK = new ArrayDeque<>();
    private static volatile long epoch;
    private static volatile boolean hasWork;
    private static final ThreadLocal<Drain> CURRENT_DRAIN = new ThreadLocal<>();

    // Frame boundaries and drains are both owned by the client thread.
    private static final ClientFrameBudget FRAME = new ClientFrameBudget();
    private static final boolean SHARE_FRAME = !Boolean.getBoolean("jet.disableNextGeneration")
        && !Boolean.getBoolean("jet.disableSharedFrameBudget");
    private static long frameStart;
    private static int publicationDeferrals, cappedTicks;
    private static int extraDrains;
    private static long extraNanos;
    private static int limiterVisits, eligibleFrames, slackFrames, lastLimit;
    private static int rawLimiterVisits, blockedHeads;

    private static final class Drain {
        final long deadline;
        final long epoch;
        final boolean extra;
        int slots;
        QueueProfile.Drain interval;
        QueueProfile.Step step;

        Drain(long deadline, long epoch, boolean extra) {
            this.extra = extra;
            this.deadline = deadline;
            this.epoch = epoch;
        }
    }

    private JeiOptClientTickQueue() {
    }

    private record Work(boolean frameSafe, long generation, long epoch, CompletableFuture<?> owner, String kind,
                        BooleanSupplier step) {
        boolean active() {
            return epoch == JeiOptClientTickQueue.epoch && JeiOptRuntimeState.isCurrent(generation)
                && (owner == null || !owner.isDone());
        }

        void cancel() {
            if (owner != null) {
                owner.cancel(false);
            }
        }
    }

    public static void enqueue(BooleanSupplier work) {
        enqueue(JeiOptExecutors.currentJeiStartGeneration(), null, work);
    }

    public static void enqueue(long generation, CompletableFuture<?> owner, BooleanSupplier step) {
        enqueue(generation, owner, "tick", step);
    }

    public static void enqueue(long generation, CompletableFuture<?> owner, String kind, BooleanSupplier step) {
        offer(new Work(false, generation, epoch, owner, kind, Objects.requireNonNull(step, "step")));
    }

    /** Eligible for a second opportunity between ticks. Never promote tick barriers or finalizers. */
    public static void enqueueIndex(long generation, CompletableFuture<?> owner, BooleanSupplier step) {
        enqueueIndex(generation, owner, "index", step);
    }

    public static void enqueueIndex(long generation, CompletableFuture<?> owner, String kind, BooleanSupplier step) {
        offer(new Work(true, generation, epoch, owner, kind, Objects.requireNonNull(step, "step")));
    }

    /** Count completed units only. Kinds are deliberately separate (entries, names, plugins, storages). */
    public static void processed(int count) {
        if (!QueueProfile.ENABLED || count <= 0) return;
        Drain drain = CURRENT_DRAIN.get();
        if (drain != null && drain.step != null) drain.step.items += count;
    }

    public static boolean inExtraFrame() {
        Drain drain = CURRENT_DRAIN.get();
        return drain != null && drain.extra;
    }

    /** Continue a completed step only while draining this epoch and without passing queued owners. */
    public static void continueOrEnqueue(long generation, CompletableFuture<?> owner, BooleanSupplier step, long reserveNanos) {
        Drain drain = CURRENT_DRAIN.get();
        Work work = new Work(false, generation, drain == null ? epoch : drain.epoch, owner, "continuation", step);
        if (drain != null && !drain.extra && !hasWork && work.active() && hasTimeRemaining(reserveNanos)) {
            try {
                if (step.getAsBoolean()) {
                    return;
                }
            } catch (RuntimeException | LinkageError failure) {
                owner.completeExceptionally(failure);
                return;
            }
        }
        // Recheck after the inline step. A builder may have cancelled the owner or cleared the queue.
        offer(work);
    }

    private static void offer(Work work) {
        synchronized (LOCK) {
            if (work.active()) {
                WORK.add(work);
                hasWork = true;
                return;
            }
        }
        work.cancel();
    }

    public static void enqueue(Runnable work) {
        Objects.requireNonNull(work, "work");
        enqueue(() -> {
            work.run();
            return true;
        });
    }

    public static void awaitNextClientTick() {
        if (!JeiOptExecutors.isJeiStartThread()) {
            throw new IllegalStateException("Only the JEI startup thread may wait for a tick");
        }
        JeiOptExecutors.checkJeiStartActive();
        long generation = JeiOptExecutors.currentJeiStartGeneration();
        CompletableFuture<Void> barrier = new CompletableFuture<>();
        JeiOptRuntimeState.track(generation, barrier);
        enqueue(generation, barrier, "barrier", () -> {
            barrier.complete(null);
            return true;
        });
        try {
            JeiOptExecutors.awaitJeiStartTask(barrier);
        } finally {
            // An interrupt can end the wait while the client is still between ticks.
            barrier.cancel(false);
        }
    }

    public static boolean hasTimeRemaining() {
        return hasTimeRemaining(0);
    }

    public static boolean hasTimeRemaining(long minimumNanos) {
        Drain drain = CURRENT_DRAIN.get();
        return drain == null || drain.deadline - System.nanoTime() > minimumNanos;
    }

    /** Split only the unspent time among the current step and the remaining original owners.
     * New submissions and requeued work are ineligible until the next drain. */
    public static long sliceDeadline(long now) {
        Drain drain = CURRENT_DRAIN.get();
        if (drain == null) {
            return Long.MAX_VALUE;
        }
        if (drain.slots <= 1 || drain.deadline - now <= 0) {
            return drain.deadline;
        }
        return now + (drain.deadline - now) / drain.slots;
    }

    public static int size() {
        synchronized (LOCK) {
            return WORK.size();
        }
    }

    public static void clear() {
        List<Work> abandoned;
        synchronized (LOCK) {
            epoch++; // A step already executing must not enqueue itself again after a reentrant clear.
            abandoned = List.copyOf(WORK);
            WORK.clear();
            extraDrains = 0;
            extraNanos = 0;
            limiterVisits = eligibleFrames = slackFrames = lastLimit = 0;
            rawLimiterVisits = blockedHeads = 0;
            publicationDeferrals = cappedTicks = 0;
            FRAME.resetWork();
            frameStart = 0;
            hasWork = false;
        }
        // Completion handlers can run inline and submit new work.
        abandoned.forEach(Work::cancel);
    }

    public static boolean beginFrame(boolean renderLevel) {
        long now = System.nanoTime();
        FRAME.enter(renderLevel, now);
        frameStart = FRAME.outer() && hasWork && CURRENT_DRAIN.get() == null && JeiOptFeatureFlags.frameSlackScheduling()
            ? now : 0;
        return FRAME.outer();
    }

    public static long previousFrameWork() {
        return FRAME.previousSpent();
    }

    public static void renderOnly() {
        frameStart = 0;
    }

    public static void leaveFrame() {
        FRAME.leave();
        frameStart = 0;
    }

    public static long frameId() {
        return FRAME.id();
    }

    /** Return zero to yield. A real slice always permits at least one callback to make progress. */
    public static long callbackBudget(long now, boolean atomic) {
        long budget = SHARE_FRAME
            ? FRAME.claim(now, lastLimit, atomic, JeiOptFeatureFlags.frameSlackScheduling())
            : 8_000_000L;
        if (budget == ClientFrameBudget.YIELD) {
            publicationDeferrals++;
            return 0;
        }
        return Math.max(1, Math.min(budget, sliceDeadline(now) - now));
    }

    /** Only spend time from a real FPS cap. Uncapped and nested render-only frames keep tick scheduling. */
    public static void endFrame(int fps) {
        long start = frameStart;
        frameStart = 0;
        if (QueueProfile.ENABLED) rawLimiterVisits++;
        if (!hasWork) return;
        limiterVisits++;
        lastLimit = fps;
        long observed = epoch;
        try (var interval = profile(true, fps)) {
            if (start == 0 || !JeiOptFeatureFlags.enabled()) {
                if (interval != null) interval.outcome = !interval.scheduling ? "disabled"
                    : !interval.outer ? "nested" : "no-start-or-tick-spent";
                return;
            }
            eligibleFrames++;
            long now = System.nanoTime();
            long budget = ClientFrameBudget.extraBudget(now - start, fps, JeiOptFeatureFlags.ingredientFilterBudgetMs());
            if (interval != null) {
                interval.elapsedBeforeNs = now - start;
                interval.budgetNs = budget;
            }
            if (budget <= 0) {
                if (interval != null) interval.outcome = fps <= 0 || fps >= 260 ? "uncapped" : "no-slack";
                return;
            }
            slackFrames++;
            if (drainFrame(now + budget, interval)) {
                long elapsed = System.nanoTime() - now;
                if (observed == epoch) {
                    extraDrains++;
                    extraNanos += elapsed;
                }
                FRAME.account(elapsed);
                if (interval != null) interval.outcome = observed != epoch ? "retired" :
                    interval.steps == 0 ? "no-active-step" : "drained";
            } else {
                if (observed == epoch) blockedHeads++;
                if (interval != null) interval.outcome = "head-blocked";
            }
        }
    }

    private static QueueProfile.Drain profile(boolean extra, int fps) {
        if (!QueueProfile.ENABLED) return null;
        var event = new QueueProfile.Drain(frameId(), extra, fps, FRAME.outer(),
            JeiOptFeatureFlags.enabled() && JeiOptFeatureFlags.frameSlackScheduling());
        synchronized (LOCK) {
            Work head = WORK.peek();
            event.head = head == null ? "empty" : head.kind();
        }
        return event;
    }

    public static String frameSummary() {
        return "extraDrains=" + extraDrains + ", extraMs=" + TimeUnit.NANOSECONDS.toMillis(extraNanos)
            + ", limiterVisits=" + limiterVisits + ", lastLimit=" + lastLimit
            + ", eligibleFrames=" + eligibleFrames + ", slackFrames=" + slackFrames
            + ", rawLimiterVisits=" + (QueueProfile.ENABLED ? rawLimiterVisits : -1) + ", blockedHeads=" + blockedHeads
            + ", slackEnabled=" + JeiOptFeatureFlags.frameSlackScheduling() + ", sharedBudget=" + SHARE_FRAME
            + ", cappedTicks=" + cappedTicks + ", callbackDeferrals=" + publicationDeferrals;
    }

    static boolean drainFrame(long deadline) {
        return drainFrame(deadline, null);
    }

    private static boolean drainFrame(long deadline, QueueProfile.Drain interval) {
        int count = 0;
        long current;
        synchronized (LOCK) {
            current = epoch;
            for (Work work : WORK) {
                if (!work.frameSafe()) {
                    break;
                }
                count++;
            }
        }
        if (count == 0) {
            return false;
        }
        var state = new Drain(deadline, current, true);
        state.interval = interval;
        drain(count, state);
        return true;
    }

    public static void drainForCurrentTick() {
        if (!hasWork || CURRENT_DRAIN.get() != null) {
            return;
        }
        if (!JeiOptFeatureFlags.enabled()) {
            clear();
            return;
        }

        int remaining = size();
        if (remaining == 0) {
            return;
        }

        int budgetMs = JeiOptFeatureFlags.ingredientFilterBudgetMs();
        long budget = TimeUnit.MILLISECONDS.toNanos(budgetMs);
        if (SHARE_FRAME) {
            budget = FRAME.remaining(budget);
            if (budget <= 0) {
                cappedTicks++;
                try (var interval = profile(false, lastLimit)) {
                    if (interval != null) interval.outcome = "capped-tick";
                }
                return;
            }
        }
        long start = System.nanoTime();
        frameStart = 0; // This frame already spent its tick budget.
        try (var interval = profile(false, lastLimit)) {
            Drain state = new Drain(start + budget, epoch, false);
            state.interval = interval;
            if (interval != null) interval.budgetNs = budget;
            drain(remaining, state);
            if (interval != null) interval.outcome = state.epoch != epoch ? "retired"
                : interval.steps == 0 ? "no-active-step" : "drained";
        } finally {
            FRAME.account(System.nanoTime() - start);
        }
    }

    static void drain(int remaining, long deadline) {
        drain(remaining, new Drain(deadline, epoch, false));
    }

    private static void drain(int remaining, Drain drain) {
        CURRENT_DRAIN.set(drain);
        try {
            while (remaining > 0 && hasTimeRemaining()) {
                Work work = poll(drain);
                if (work == null) {
                    return;
                }
                drain.slots = remaining--;
                if (!work.active()) {
                    work.cancel();
                    continue;
                }

                boolean complete;
                if (drain.interval != null) drain.step = new QueueProfile.Step(drain.interval, work.kind());
                try {
                    complete = work.step().getAsBoolean();
                    if (drain.step != null) {
                        drain.step.complete = complete;
                        drain.step.failed = false;
                    }
                } catch (RuntimeException | LinkageError e) {
                    if (work.owner() != null) {
                        work.owner().completeExceptionally(e);
                    }
                    ModInfo.LOGGER.error("JEI Optimize client tick work failed; dropping task", e);
                    continue;
                } finally {
                    if (drain.step != null) {
                        drain.step.finish(drain.interval);
                        drain.step = null;
                    }
                }

                if (!complete) {
                    offer(work);
                }
            }
        } finally {
            CURRENT_DRAIN.remove();
        }
    }

    private static Work poll(Drain drain) {
        synchronized (LOCK) {
            if (epoch != drain.epoch || (drain.extra && (WORK.isEmpty() || !WORK.peek().frameSafe()))) {
                return null;
            }
            Work next = WORK.poll();
            hasWork = !WORK.isEmpty();
            return next;
        }
    }
}

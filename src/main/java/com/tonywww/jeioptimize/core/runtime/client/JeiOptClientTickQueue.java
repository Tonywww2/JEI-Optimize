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

    private static final class Drain {
        final long deadline;
        final long epoch;
        int slots;

        Drain(long deadline, long epoch) {
            this.deadline = deadline;
            this.epoch = epoch;
        }
    }

    private JeiOptClientTickQueue() {
    }

    private record Work(long generation, long epoch, CompletableFuture<?> owner, BooleanSupplier step) {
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
        offer(new Work(generation, epoch, owner, Objects.requireNonNull(step, "step")));
    }

    /** Continue a completed step only while draining this epoch and without passing queued owners. */
    public static void continueOrEnqueue(long generation, CompletableFuture<?> owner, BooleanSupplier step, long reserveNanos) {
        Drain drain = CURRENT_DRAIN.get();
        Work work = new Work(generation, drain == null ? epoch : drain.epoch, owner, step);
        if (drain != null && !hasWork && work.active() && hasTimeRemaining(reserveNanos)) {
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
        enqueue(generation, barrier, () -> {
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
            hasWork = false;
        }
        // Completion handlers can run inline and submit new work.
        abandoned.forEach(Work::cancel);
    }

    public static void drainForCurrentTick() {
        if (!hasWork) {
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
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(budgetMs);
        drain(remaining, deadline);
    }

    static void drain(int remaining, long deadline) {
        Drain drain = new Drain(deadline, epoch);
        CURRENT_DRAIN.set(drain);
        try {
            while (remaining > 0 && hasTimeRemaining()) {
                Work work = poll();
                if (work == null) {
                    return;
                }
                drain.slots = remaining--;
                if (!work.active()) {
                    work.cancel();
                    continue;
                }

                boolean complete;
                try {
                    complete = work.step().getAsBoolean();
                } catch (RuntimeException | LinkageError e) {
                    if (work.owner() != null) {
                        work.owner().completeExceptionally(e);
                    }
                    ModInfo.LOGGER.error("JEI Optimize client tick work failed; dropping task", e);
                    continue;
                }

                if (!complete) {
                    offer(work);
                }
            }
        } finally {
            CURRENT_DRAIN.remove();
        }
    }

    private static Work poll() {
        synchronized (LOCK) {
            Work next = WORK.poll();
            hasWork = !WORK.isEmpty();
            return next;
        }
    }
}
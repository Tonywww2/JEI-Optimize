package com.tonywww.jeioptimize.runtime;

import com.tonywww.jeioptimize.JeiOptimize;
import com.tonywww.jeioptimize.config.JeiOptFeatureFlags;

import java.util.ArrayDeque;
import java.util.Objects;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

public final class JeiOptClientTickQueue {
    private static final Object LOCK = new Object();
    private static final Queue<BooleanSupplier> WORK = new ArrayDeque<>();
    private static volatile boolean hasWork;
    private static final ThreadLocal<Long> CURRENT_DEADLINE_NANOS = new ThreadLocal<>();

    private JeiOptClientTickQueue() {
    }

    public static void enqueue(BooleanSupplier work) {
        Objects.requireNonNull(work, "work");
        synchronized (LOCK) {
            WORK.add(work);
            hasWork = true;
        }
    }

    public static void enqueue(Runnable work) {
        Objects.requireNonNull(work, "work");
        enqueue(() -> {
            work.run();
            return true;
        });
    }

    public static void awaitNextClientTick() {
        CompletableFuture<Void> barrier = new CompletableFuture<>();
        enqueue(() -> barrier.complete(null));
        JeiOptExecutors.awaitJeiStartTask(barrier);
    }

    public static boolean hasTimeRemaining() {
        return hasTimeRemaining(0);
    }

    static boolean hasTimeRemaining(long minimumNanos) {
        Long deadlineNanos = CURRENT_DEADLINE_NANOS.get();
        return deadlineNanos == null || deadlineNanos - System.nanoTime() > minimumNanos;
    }

    public static int size() {
        synchronized (LOCK) {
            return WORK.size();
        }
    }

    public static void clear() {
        synchronized (LOCK) {
            WORK.clear();
            hasWork = false;
        }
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
        CURRENT_DEADLINE_NANOS.set(deadline);
        try {
            while (remaining > 0 && hasTimeRemaining()) {
                BooleanSupplier work = poll();
                if (work == null) {
                    return;
                }
                remaining--;

                boolean complete;
                try {
                    complete = work.getAsBoolean();
                } catch (RuntimeException | LinkageError e) {
                    JeiOptimize.LOGGER.error("JEI Optimize client tick work failed; dropping task", e);
                    continue;
                }

                if (!complete) {
                    enqueue(work);
                }
            }
        } finally {
            CURRENT_DEADLINE_NANOS.remove();
        }
    }

    private static BooleanSupplier poll() {
        synchronized (LOCK) {
            BooleanSupplier next = WORK.poll();
            hasWork = !WORK.isEmpty();
            return next;
        }
    }
}
package com.tonywww.jeioptimize.core.runtime;

import com.tonywww.jeioptimize.core.config.JeiOptConfigSnapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class JeiOptRuntimeState {
    private static final Object LOCK = new Object();
    private static volatile long currentGeneration;
    private static final List<CompletableFuture<?>> pendingTasks = new ArrayList<>();
    private static boolean started;
    private static volatile boolean runtimeUnloadedOnce;

    private JeiOptRuntimeState() {
    }

    /** JEI can call stop before the first start. Only an actual earlier start prevents warmup. */
    public static boolean hasRuntimeUnloadedOnce() {
        return runtimeUnloadedOnce;
    }

    public static long beginStart() {
        return advanceGeneration(true);
    }

    public static void invalidate() {
        invalidateAndGetGeneration();
    }

    /** Return the retired world's cleanup token, even if a cancellation handler reenters startup. */
    public static long invalidateAndGetGeneration() {
        return advanceGeneration(false);
    }

    private static long advanceGeneration(boolean starting) {
        List<CompletableFuture<?>> oldTasks;
        long generation;
        synchronized (LOCK) {
            if (starting) {
                JeiOptConfigSnapshot.capture();
            } else {
                JeiOptConfigSnapshot.clear();
            }
            runtimeUnloadedOnce = started;
            started |= starting;
            oldTasks = drainTasksLocked();
            generation = ++currentGeneration;
        }
        // Publish the new generation before any synchronous completion callback can run.
        cancel(oldTasks);
        return generation;
    }

    public static long currentGeneration() {
        return currentGeneration;
    }

    public static boolean isCurrent(long generation) {
        return currentGeneration == generation;
    }

    public static void track(long generation, CompletableFuture<?> task) {
        if (task == null || task.isDone()) {
            return;
        }
        boolean current;
        synchronized (LOCK) {
            current = currentGeneration == generation;
            if (current) {
                pendingTasks.add(task);
            }
        }
        if (current) {
            task.whenComplete((ignoredResult, ignoredError) -> untrack(task));
        } else {
            task.cancel(false);
        }
    }

    public static void untrack(CompletableFuture<?> task) {
        synchronized (LOCK) {
            pendingTasks.remove(task);
        }
    }

    private static List<CompletableFuture<?>> drainTasksLocked() {
        List<CompletableFuture<?>> tasks = List.copyOf(pendingTasks);
        pendingTasks.clear();
        return tasks;
    }

    private static void cancel(List<CompletableFuture<?>> tasks) {
        for (CompletableFuture<?> task : tasks) {
            task.cancel(true);
        }
    }
}

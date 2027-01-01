package com.tonywww.jeioptimize.core.recipe.client;

import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;

import java.util.ArrayDeque;
import java.util.function.BooleanSupplier;

/** Splits only JET's own compaction. JEI still visits its live tables synchronously and in order. */
public final class RecipeIndexCompaction implements BooleanSupplier {
    private static final ThreadLocal<RecipeIndexCompaction> ACTIVE = new ThreadLocal<>();
    private final ArrayDeque<BooleanSupplier> jobs = new ArrayDeque<>();
    private Runnable visit;

    public RecipeIndexCompaction(Runnable visit) {
        this.visit = visit;
    }

    static void submit(BooleanSupplier job) {
        RecipeIndexCompaction batch = ACTIVE.get();
        if (batch == null) {
            // Respect explicit synchronous compact() calls, including disabled delayCompact.
            while (!job.getAsBoolean()) {
                // Complete this bounded row inline.
            }
        } else {
            batch.jobs.add(job);
        }
    }

    @Override public boolean getAsBoolean() {
        long start = System.nanoTime();
        long deadline = Math.min(start + 1_500_000L, JeiOptClientTickQueue.sliceDeadline(start));
        return advance(() -> deadline - System.nanoTime() > 0);
    }

    boolean advance(BooleanSupplier hasTime) {
        if (visit != null) {
            RecipeIndexCompaction previous = ACTIVE.get();
            ACTIVE.set(this);
            try {
                visit.run();
            } finally {
                visit = null;
                if (previous == null) {
                    ACTIVE.remove();
                } else {
                    ACTIVE.set(previous);
                }
            }
        }
        while (!jobs.isEmpty() && hasTime.getAsBoolean()) {
            if (jobs.element().getAsBoolean()) {
                jobs.remove();
            }
        }
        return jobs.isEmpty();
    }
}

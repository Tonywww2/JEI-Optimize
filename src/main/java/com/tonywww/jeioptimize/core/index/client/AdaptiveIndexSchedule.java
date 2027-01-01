package com.tonywww.jeioptimize.core.index.client;

import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;

import java.util.function.BooleanSupplier;

/** One build and one client thread. No sample or unused allowance carries over to another build. */
final class AdaptiveIndexSchedule implements BooleanSupplier {
    private long started;
    private long deadline;
    private long perItem;
    private long reserve;
    private boolean underPressure;
    private boolean backpressured;

    void begin() {
        long now = System.nanoTime();
        begin(now, JeiOptClientTickQueue.sliceDeadline(now), JeiOptClientTickQueue.inExtraFrame());
    }

    void begin(long now, long limit, boolean extra) {
        boolean late = started != 0 && now - started > 75_000_000L;
        started = now;
        deadline = limit;
        // A callback is indivisible. Protect the end of a slice, but avoid sacrificing an
        // entire tick because of a single expensive tooltip, a collection pause or a long gap.
        long remaining = Math.max(0L, limit - now);
        // In a sub-tick opportunity just one more tooltip can exhaust the slice.
        boolean shortExtra = extra && remaining < 2_000_000L;
        long cap = Math.min(250_000L, remaining / (shortExtra ? 2 : 16));
        reserve = Math.min(cap, shortExtra || underPressure || late ? perItem : perItem / 2);
    }

    @Override
    public boolean getAsBoolean() {
        return admits(System.nanoTime());
    }

    boolean admits(long now) {
        return deadline - now > reserve;
    }

    /** Start the writer around mid-slice. Under pressure prefer fewer, larger submissions. */
    int writerBatchSize() {
        if (perItem == 0 || backpressured) {
            return 128;
        }
        long halfSlice = (deadline - started - reserve) / 2;
        return (int) Math.max(16L, Math.min(128L, halfSlice / perItem));
    }

    void end(int count, boolean blocked) {
        end(System.nanoTime(), count, blocked);
    }

    void end(long now, int count, boolean blocked) {
        backpressured = blocked;
        if (count <= 0) {
            return;
        }
        long sample = Math.max(1L, Math.min(10_000_000L, (now - started) / count));
        perItem = perItem == 0 ? sample : (perItem * 3 + sample) / 4;
        underPressure = now - deadline > 100_000L;
    }
}

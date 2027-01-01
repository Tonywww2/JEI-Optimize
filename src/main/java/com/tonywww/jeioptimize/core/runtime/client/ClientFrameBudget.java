package com.tonywww.jeioptimize.core.runtime.client;

/** One allowance per outer game frame. Several catch-up ticks can run before the next draw. */
final class ClientFrameBudget {
    static final long SLICE = 2_000_000L;
    static final long COMMIT = 4_000_000L;
    static final long YIELD = -1;
    private static final int BASE_FPS = 60;
    private static final int UNLIMITED = 260;
    private static final long DRAW_RESERVE = 2_500_000L;
    private static final long MIN_EXTRA = 2_000_000L;
    private static final long MAX_EXTRA = 8_000_000L;

    private long serial, start, spent, previousSpent;
    private int depth, lateFrames;
    private boolean active, claimed;

    void enter(boolean regular, long now) {
        if (depth++ != 0) return;
        active = regular;
        if (regular) {
            serial++;
            start = now;
            previousSpent = spent;
            spent = 0L;
            claimed = false;
        }
    }

    void leave() {
        if (depth > 0 && --depth == 0) active = false;
    }

    boolean outer() {
        return active && depth == 1;
    }

    long id() {
        return active ? serial : 0;
    }

    long previousSpent() {
        return previousSpent;
    }

    long remaining(long budget) {
        if (depth == 0) return budget;
        return outer() ? Math.max(0L, budget - spent) : 0L;
    }

    void account(long nanos) {
        if (active) spent += Math.max(nanos, 0L);
    }

    /** The limiter runs after drawing. Protect its tail and never borrow time from the next frame. */
    static long extraBudget(long elapsed, int fps, int budgetMs) {
        if (elapsed < 0 || fps <= 0 || fps >= UNLIMITED || budgetMs <= 0) return 0;
        int rate = Math.max(BASE_FPS, fps);
        // Available slack shrinks faster than the frame period as the cap approaches
        // the render rate. Taper both thresholds quadratically down to fixed floors.
        long reserve = Math.max(400_000L, DRAW_RESERVE * BASE_FPS * BASE_FPS / (rate * rate));
        long minimum = Math.max(250_000L, MIN_EXTRA * BASE_FPS * BASE_FPS / (rate * rate));
        long available = 1_000_000_000L / rate - elapsed - reserve;
        if (available <= minimum) return 0;
        return Math.min(available, Math.min(MAX_EXTRA * BASE_FPS / rate, budgetMs * 1_000_000L));
    }

    long claim(long now, int fps, boolean atomic, boolean scaleWithFps) {
        long target = atomic ? COMMIT : SLICE;
        if (depth == 0) return target; // No reliable frame marker. Fall back to one normal tick slice.
        if (!outer() || claimed) return YIELD;
        claimed = true;
        int rate = fps > BASE_FPS && fps < UNLIMITED ? fps : BASE_FPS;
        long reserve = scaleWithFps ? DRAW_RESERVE * BASE_FPS / rate : DRAW_RESERVE;
        long left = 1_000_000_000L / rate - reserve - Math.max(0L, now - start);
        if (left < (atomic ? target : 250_000L)) {
            // This is required tick work, never extra frame work. At high caps waiting
            // three ticks for each small plugin can stall an entire registration stage.
            boolean shortFrame = scaleWithFps && !atomic && rate >= 120;
            if (++lateFrames <= (shortFrame ? 1 : 2)) return YIELD;
            left = atomic ? 1 : (shortFrame ? 500_000L : 250_000L);
        }
        lateFrames = 0;
        return Math.min(target, left);
    }

    void resetWork() {
        lateFrames = 0;
        // Generation changes inside a frame must not issue another allowance.
    }
}

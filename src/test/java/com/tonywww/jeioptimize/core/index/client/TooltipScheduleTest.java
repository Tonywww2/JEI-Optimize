package com.tonywww.jeioptimize.core.index.client;

public final class TooltipScheduleTest {
    private TooltipScheduleTest() {}

    public static void verify() {
        var schedule = new AdaptiveIndexSchedule();
        schedule.begin(1, 10_000_001, false);
        if (!schedule.admits(10_000_000) || schedule.admits(10_000_001)) {
            throw new AssertionError("deadline");
        }
        schedule.end(10_000_001, 100, false);
        schedule.begin(50_000_000, 60_000_000, false);
        if (schedule.writerBatchSize() != 49 || schedule.admits(59_960_000) || !schedule.admits(59_940_000)) {
            throw new AssertionError("recent cost and mid-slice dispatch");
        }
        schedule.end(60_200_000, 100, true);
        schedule.begin(100_000_000, 110_000_000, false);
        if (schedule.writerBatchSize() != 128 || schedule.admits(109_930_000)) {
            throw new AssertionError("backpressure and overrun");
        }
        var shortSlice = new AdaptiveIndexSchedule();
        shortSlice.begin(1, 10_000_001, false);
        shortSlice.end(10_000_001, 50, false);
        shortSlice.begin(11_000_000, 11_500_000, true);
        if (!shortSlice.admits(11_299_999) || shortSlice.admits(11_300_000)) {
            throw new AssertionError("short extra slice reserves the recent per-item cost");
        }
    }
}

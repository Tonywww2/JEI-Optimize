package com.tonywww.jeioptimize.core.diagnostics.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.JeiMemoryDiagnostics;
import com.tonywww.jeioptimize.core.diagnostics.JeiRuntimeGeneration;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.platform.diagnostics.JeiRuntimeVersion;
import com.tonywww.jeioptimize.platform.diagnostics.client.JeiOptDiagnostics;
/** Observes startup. Runtime installation and the first sidebar draw are separate events. */
public final class JeiOptStartupDiagnostics {
    private static volatile StartupTiming startupTiming;

    private JeiOptStartupDiagnostics() {}

    public static void starting(long generation) {
        JeiMemoryDiagnostics.begin(generation);
        String jeiVersion = JeiRuntimeVersion.detect();
        ModInfo.LOGGER.info(
            "JEI Optimize starting generation {} with JEI {} ({})",
            generation,
            jeiVersion,
            JeiRuntimeGeneration.classify(jeiVersion)
        );
    }

    public static void beginTiming(long generation) {
        startupTiming = new StartupTiming(generation);
    }

    public static void onRuntimeAvailable() {
        if (!JeiOptFeatureFlags.enabled()) {
            return;
        }
        try {
            JeiOptDiagnostics.reportRegistrationCounts();
            int workerThreads = JeiOptFeatureFlags.workerThreads();
            ModInfo.LOGGER.info(
                "JEI Optimize worker configuration: {} threads, recipe warmup threshold {}, budgetedIngredientFilter={}",
                workerThreads,
                JeiOptFeatureFlags.parallelThreshold(),
                JeiOptFeatureFlags.budgetedIngredientFilter()
            );
        } catch (RuntimeException | LinkageError e) {
            ModInfo.LOGGER.warn("JEI Optimize runtime finalization failed; JEI baseline remains active", e);
        }
    }

    public static void cancelTiming(long generation) {
        StartupTiming timing = startupTiming;
        if (timing != null && timing.generation == generation) {
            timing.cancelled = true;
        }
    }

    public static void runtimePublished() {
        StartupTiming timing = startupTiming;
        if (timing != null && JeiOptRuntimeState.isCurrent(timing.generation)) {
            timing.published = true;
            ModInfo.LOGGER.info(
                "JEI startup runtime timing: generation={}, runtimePublishedAtEpochMs={}, startupToRuntimePublishedMs={}, sidebarInteractive=notMeasured",
                timing.generation, System.currentTimeMillis(), (System.nanoTime() - timing.started) / 1_000_000L);
        }
    }

    public static boolean isTimingStartup() {
        return startupTiming != null;
    }

    public static void clientTickFinished(long tickStarted) {
        StartupTiming timing = startupTiming;
        if (timing == null || tickStarted <= 0) {
            return;
        }
        if (timing.cancelled) {
            startupTiming = null;
            return;
        }
        long elapsed = System.nanoTime() - tickStarted;
        timing.ticks++;
        timing.totalTickNanos += elapsed;
        timing.maxTickNanos = Math.max(timing.maxTickNanos, elapsed);
        if (timing.published) {
            ModInfo.LOGGER.info(
                "JEI startup client tick timing: generation={}, fullClientTicks={}, totalClientTickMs={}, maxClientTickMs={}",
                timing.generation, timing.ticks, timing.totalTickNanos / 1_000_000L, timing.maxTickNanos / 1_000_000L);
            startupTiming = null;
        }
    }

    public static void clearTiming() {
        startupTiming = null;
    }

    private static final class StartupTiming {
        private final long generation;
        private final long started = System.nanoTime();
        private long ticks;
        private long totalTickNanos;
        private long maxTickNanos;
        private volatile boolean published;
        private volatile boolean cancelled;

        private StartupTiming(long generation) {
            this.generation = generation;
        }
    }
}

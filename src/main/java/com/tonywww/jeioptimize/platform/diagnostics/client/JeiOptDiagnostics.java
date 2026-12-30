package com.tonywww.jeioptimize.platform.diagnostics.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.JeiOptStallWatchdog;
import net.minecraft.resources.ResourceLocation;

import java.util.Comparator;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public final class JeiOptDiagnostics {
    private static final long LOG_THRESHOLD_NANOS = TimeUnit.MILLISECONDS.toNanos(1);

    private JeiOptDiagnostics() {
    }

    public static void callPluginWithTiming(String title, ResourceLocation pluginUid, Runnable call) {
        if (!JeiOptFeatureFlags.stallWatchdog()) {
            runWithTiming(title, pluginUid, call);
            return;
        }
        JeiOptStallWatchdog.run(title + ": " + pluginUid, () -> runWithTiming(title, pluginUid, call));
    }

    private static void runWithTiming(String title, ResourceLocation pluginUid, Runnable call) {
        if (!JeiOptFeatureFlags.pluginTiming()) {
            call.run();
            return;
        }

        long startTime = System.nanoTime();
        try {
            call.run();
        } finally {
            long elapsedNanos = System.nanoTime() - startTime;
            if (elapsedNanos >= LOG_THRESHOLD_NANOS) {
                ModInfo.LOGGER.info("JEI plugin phase '{}' for {} took {}", title, pluginUid, formatDuration(elapsedNanos));
            }
        }
    }

    public static void reportRegistrationCounts() {
        if (!JeiOptFeatureFlags.registrationCounts()) {
            return;
        }
        Map<ResourceLocation, Map<JeiPluginCallContext.RegistrationMetric, Long>> counts =
            JeiPluginCallContext.snapshotCounts();
        if (counts.isEmpty()) {
            ModInfo.LOGGER.info("JEI Optimize registration counts: none recorded");
            return;
        }
        counts.entrySet().stream()
            .sorted(Comparator.comparingLong(
                (Map.Entry<ResourceLocation, Map<JeiPluginCallContext.RegistrationMetric, Long>> entry) ->
                    entry.getValue().getOrDefault(JeiPluginCallContext.RegistrationMetric.RECIPES, 0L)).reversed())
            .forEach(entry -> ModInfo.LOGGER.info(
                "JEI Optimize registration counts for {}: {}", entry.getKey(), formatCounts(entry.getValue())));
        JeiPluginCallContext.clearCounts();
    }

    private static String formatCounts(Map<JeiPluginCallContext.RegistrationMetric, Long> counts) {
        StringBuilder builder = new StringBuilder();
        for (JeiPluginCallContext.RegistrationMetric metric : JeiPluginCallContext.RegistrationMetric.values()) {
            Long value = counts.get(metric);
            if (value != null && value > 0) {
                if (builder.length() > 0) {
                    builder.append(", ");
                }
                builder.append(metric).append('=').append(value);
            }
        }
        return builder.toString();
    }

    private static String formatDuration(long elapsedNanos) {
        if (elapsedNanos >= TimeUnit.SECONDS.toNanos(1)) {
            return String.format(Locale.ROOT, "%.3f s", elapsedNanos / 1_000_000_000.0);
        }
        if (elapsedNanos >= TimeUnit.MILLISECONDS.toNanos(1)) {
            return String.format(Locale.ROOT, "%.3f ms", elapsedNanos / 1_000_000.0);
        }
        if (elapsedNanos >= TimeUnit.MICROSECONDS.toNanos(1)) {
            return String.format(Locale.ROOT, "%.3f us", elapsedNanos / 1_000.0);
        }
        return elapsedNanos + " ns";
    }
}
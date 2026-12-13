package com.tonywww.jeioptimize.instrumentation;

import com.tonywww.jeioptimize.JeiOptimize;
import com.tonywww.jeioptimize.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.runtime.JeiOptExecutors;
import com.tonywww.jeioptimize.runtime.JeiOptRuntimeState;
import net.minecraft.resources.ResourceLocation;

import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

public final class JeiPluginCallContext {
    private static final ThreadLocal<ActivePluginCall> CURRENT_CALL = new ThreadLocal<>();
    private static final Object LOCK = new Object();
    private static final Map<ResourceLocation, EnumMap<RegistrationMetric, Long>> COUNTS = new LinkedHashMap<>();

    private JeiPluginCallContext() {
    }

    public static void runWithPlugin(ActivePluginCall call, Runnable runnable) {
        Objects.requireNonNull(runnable, "runnable");
        ActivePluginCall previous = CURRENT_CALL.get();
        CURRENT_CALL.set(call);
        try {
            runnable.run();
        } finally {
            if (previous == null) {
                CURRENT_CALL.remove();
            } else {
                CURRENT_CALL.set(previous);
            }
        }
    }

    public static Optional<ActivePluginCall> currentCall() {
        return Optional.ofNullable(CURRENT_CALL.get());
    }

    public static void record(RegistrationMetric metric, long amount) {
        if (!JeiOptFeatureFlags.registrationCounts() || amount <= 0) {
            return;
        }
        ActivePluginCall call = CURRENT_CALL.get();
        if (call == null) {
            return;
        }
        synchronized (LOCK) {
            if (!JeiOptRuntimeState.isCurrent(call.generation())) {
                return;
            }
            COUNTS.computeIfAbsent(call.pluginUid(), ignored -> new EnumMap<>(RegistrationMetric.class))
                .merge(metric, amount, Long::sum);
        }
    }

    public static Map<ResourceLocation, Map<RegistrationMetric, Long>> snapshotCounts() {
        synchronized (LOCK) {
            Map<ResourceLocation, Map<RegistrationMetric, Long>> snapshot = new LinkedHashMap<>();
            COUNTS.forEach((pluginUid, counts) -> snapshot.put(pluginUid, Map.copyOf(counts)));
            return Map.copyOf(snapshot);
        }
    }

    public static void clearCounts() {
        synchronized (LOCK) {
            COUNTS.clear();
        }
    }

    public enum RegistrationMetric {
        INGREDIENT_TYPES,
        EXTRA_INGREDIENTS,
        INGREDIENT_ALIASES,
        RECIPES,
        INGREDIENT_INFO_RECIPES,
        RECIPE_CATEGORIES,
        RECIPE_CATALYSTS
    }

    public record ActivePluginCall(String phase, ResourceLocation pluginUid, String pluginClass, long generation) {
        public ActivePluginCall(String phase, ResourceLocation pluginUid, String pluginClass) {
            this(phase, pluginUid == null ? unknownPlugin() : pluginUid, pluginClass,
                JeiOptExecutors.currentJeiStartGeneration());
        }
    }

    private static ResourceLocation unknownPlugin() {
        //? if forge {
        return new ResourceLocation(JeiOptimize.MOD_ID, "unknown_plugin");
        //?} else {
        /*return ResourceLocation.fromNamespaceAndPath(JeiOptimize.MOD_ID, "unknown_plugin");
        *///?}
    }
}

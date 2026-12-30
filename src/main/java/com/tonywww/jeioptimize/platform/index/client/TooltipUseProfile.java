package com.tonywww.jeioptimize.platform.index.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import com.tonywww.jeioptimize.platform.runtime.client.ClientContext;
import mezz.jei.common.config.IIngredientFilterConfig;

import java.util.IdentityHashMap;

/** Diagnostic only. Keep identities for one build, never cache a tooltip or suppress a callback. */
public final class TooltipUseProfile implements AutoCloseable {
    private static final ThreadLocal<TooltipUseProfile> ACTIVE = new ThreadLocal<>();
    private final IdentityHashMap<Object, Boolean> seen = new IdentityHashMap<>();
    private TooltipUseProfile previous;
    private IIngredientFilterConfig batchConfig;
    private String settings;
    private int calls;
    private int repeats;
    private int unknown;

    public TooltipUseProfile enter() {
        previous = ACTIVE.get();
        ACTIVE.set(this);
        batchConfig = null;
        return this;
    }

    public static void record(Object receiver, IIngredientFilterConfig config) {
        TooltipUseProfile profile = ACTIVE.get();
        if (profile != null) {
            profile.observe(receiver, config);
        }
    }

    private void observe(Object receiver, IIngredientFilterConfig config) {
        if (config != batchConfig) {
            batchConfig = config;
            String current = settings(config);
            if (current == null || !current.equals(settings)) {
                seen.clear();
                settings = current;
            }
        }
        calls++;
        if (settings == null) {
            unknown++;
        } else if (seen.put(receiver, Boolean.TRUE) != null) {
            repeats++;
        }
    }

    private static String settings(IIngredientFilterConfig config) {
        try {
            // Return type and package of the mode enum have changed across releases.
            Object mode;
            try {
                mode = IIngredientFilterConfig.class.getMethod("getTooltipSearchMode").invoke(config);
            } catch (NoSuchMethodException missing) {
                var value = IIngredientFilterConfig.class.getMethod("tooltipSearchMode");
                mode = value.getReturnType().getMethod("get").invoke(value.invoke(config));
            }
            return ClientContext.language() + "/" + ResourceRevision.current() + "/" + mode + "/"
                + TooltipSearchAdapter.advancedSetting(config).getAsBoolean();
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            return null;
        }
    }

    @Override
    public void close() {
        if (previous == null) {
            ACTIVE.remove();
        } else {
            ACTIVE.set(previous);
        }
        previous = null;
    }

    public void report() {
        ModInfo.LOGGER.info("JET tooltip profile calls={} repeats={} unknown={} lastSettings={}", calls, repeats, unknown, settings);
        seen.clear();
    }
}

package com.tonywww.jeioptimize.integration;

import com.tonywww.jeioptimize.JeiOptimize;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public final class MineColoniesJeiToolScanCache {
    private static final Logger LOGGER = LogManager.getLogger(JeiOptimize.MOD_ID);
    private static final ThreadLocal<State> CURRENT = new ThreadLocal<>();
    private static final String CUSTOM_TOOL_TYPE_CLASS =
        "steve_gall.minecolonies_tweaks.api.common.tool.CustomToolType";
    private static final String TWEAKS_NAMESPACE = "minecolonies_tweaks";
    private static final String CUSTOM_TOOL_PREFIX = "custom_tools/";
    private static final String BLACKLIST_PREFIX = "tool_blacklists/";

    private MineColoniesJeiToolScanCache() {
    }

    public static <T> T runScoped(Supplier<T> action) {
        State existing = CURRENT.get();
        if (existing != null) {
            existing.match = null;
            try {
                return action.get();
            } finally {
                existing.match = null;
            }
        }

        State state = new State();
        CURRENT.set(state);
        long started = System.nanoTime();
        try {
            return action.get();
        } finally {
            CURRENT.remove();
            LOGGER.info(
                "JEI Optimize MineColonies tool scan cache reused {} of {} equipment classifications "
                    + "and bypassed {} empty Tweaks rule checks in {} ms.",
                state.hits,
                state.lookups,
                state.bypassedTweaks,
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
            );
        }
    }

    public static boolean shouldBypassEmptyTweaksRules() {
        State state = CURRENT.get();
        if (state == null || !state.canBypassTweaks()) {
            return false;
        }
        state.bypassedTweaks++;
        return true;
    }

    // Only a positive classification can lead to the level lookup. Limit its lifetime
    // to the next lookup and never serve a result to a new checkIsEquipment call.
    public static void rememberEquipment(Object type, ItemStack stack, boolean accepted) {
        State state = CURRENT.get();
        if (state == null) {
            return;
        }
        state.match = null;
        if (accepted && !state.snapshotFailed && stack != null && !stack.isEmpty()) {
            try {
                state.match = new Match(type, stack, stack.copy());
            } catch (RuntimeException | LinkageError failure) {
                state.reportFailure(failure);
            }
        }
    }

    public static boolean takeEquipmentMatch(Object type, ItemStack stack) {
        State state = CURRENT.get();
        if (state == null) {
            return false;
        }
        state.lookups++;
        Match match = state.match;
        state.match = null;
        if (match != null && match.type() == type && match.stack() == stack) {
            try {
                if (ItemStack.matches(stack, match.snapshot())) {
                    state.hits++;
                    return true;
                }
            } catch (RuntimeException | LinkageError failure) {
                state.reportFailure(failure);
            }
        }
        return false;
    }

    public static void clearMatch() {
        State state = CURRENT.get();
        if (state != null) {
            state.match = null;
        }
    }

    private record Match(Object type, ItemStack stack, ItemStack snapshot) {
    }

    private static final class State {
        private Match match;
        private boolean snapshotFailed;
        private Boolean emptyTweaksRules;
        private long lookups;
        private long hits;
        private long bypassedTweaks;

        private boolean canBypassTweaks() {
            if (emptyTweaksRules == null) {
                emptyTweaksRules = hasNoTweaksItemTags() && hasNoCustomToolTypes();
            }
            return emptyTweaksRules;
        }

        private void reportFailure(Throwable failure) {
            snapshotFailed = true;
            LOGGER.debug("MineColonies tool scan will check stacks directly after a snapshot failure", failure);
        }

        private static boolean hasNoTweaksItemTags() {
            return BuiltInRegistries.ITEM.getTags().noneMatch(tag -> {
                //? if >=26.1 {
                /*ResourceLocation location = tag.key().location();
                *///?} else {
                ResourceLocation location = tag.getFirst().location();
                //?}
                String path = location.getPath();
                boolean relevant = TWEAKS_NAMESPACE.equals(location.getNamespace())
                    && (path.startsWith(CUSTOM_TOOL_PREFIX) || path.startsWith(BLACKLIST_PREFIX));
                //? if >=26.1 {
                /*return relevant && tag.iterator().hasNext();
                *///?} else {
                return relevant && tag.getSecond().iterator().hasNext();
                //?}
            });
        }

        private static boolean hasNoCustomToolTypes() {
            try {
                Class<?> customToolType = Class.forName(
                    CUSTOM_TOOL_TYPE_CLASS,
                    false,
                    MineColoniesJeiToolScanCache.class.getClassLoader()
                );
                Method list = customToolType.getMethod("list");
                return list.invoke(null) instanceof Collection<?> values && values.isEmpty();
            } catch (ReflectiveOperationException | LinkageError ignored) {
                return false;
            }
        }
    }
}

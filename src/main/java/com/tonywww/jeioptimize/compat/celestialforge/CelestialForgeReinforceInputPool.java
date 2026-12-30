package com.tonywww.jeioptimize.compat.celestialforge;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.recipe.ItemStackRepresentativeSelector;
import com.tonywww.jeioptimize.core.recipe.RepresentativeItemLimiter;
import com.tonywww.jeioptimize.platform.recipe.RecipeIngredientAccess;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

final class CelestialForgeReinforceInputPool {
    private static final String REINFORCE_INTERFACE =
        "com.xiaoyue.celestial_forge.content.reinforce.IReinforce";
    private static final String TYPE_TEST_UTILS = "com.xiaoyue.celestial_forge.utils.TypeTestUtils";

    private final BooleanSupplier current;
    private final AtomicReference<Snapshot> snapshot = new AtomicReference<>();
    private final AtomicBoolean failureLogged = new AtomicBoolean();

    CelestialForgeReinforceInputPool(BooleanSupplier current) {
        this.current = current;
    }

    Ingredient getOrCreate(Object recipe, boolean aggressive, int representativeLimit) {
        if (recipe == null || !current.getAsBoolean()) {
            return null;
        }

        try {
            Object output = recipe.getClass().getMethod("output").invoke(recipe);
            if (output == null) {
                return null;
            }
            Method isInput = output.getClass().getMethod("isInput", ItemStack.class);
            if (!REINFORCE_INTERFACE.equals(isInput.getDeclaringClass().getName())) {
                return null;
            }
            Object rawTypes = output.getClass().getMethod("types").invoke(output);
            if (!(rawTypes instanceof List<?> types) || types.isEmpty() || types.stream().anyMatch(type -> type == null)) {
                return null;
            }

            ClassLoader classLoader = recipe.getClass().getClassLoader();
            Class<?> typeTestUtils = Class.forName(TYPE_TEST_UTILS, false, classLoader);
            Field cacheField = typeTestUtils.getField("CACHE");
            Object rawCandidates = cacheField.get(null);
            if (!(rawCandidates instanceof Map<?, ?> candidates) || candidates.isEmpty()) {
                return null;
            }

            int limit = aggressive ? Math.max(1, representativeLimit) : 0;
            PoolKey key = new PoolKey(Set.copyOf(types), limit);
            int size = candidates.size();
            Snapshot observed = snapshot.get();
            boolean sameSource = observed != null && observed.source() == candidates && observed.size() == size;
            Map<PoolKey, Ingredient> inputs = sameSource ? observed.inputs() : Map.of();
            Ingredient cached = inputs.get(key);
            Ingredient result;
            Snapshot updated = null;
            if (cached != null) {
                result = ReinforceIngredients.copyNonEmpty(cached);
            } else {
                // Item constructors, isInput, copies and even third-party type equality run without a lock.
                result = build(output, isInput, candidates, aggressive, limit);
                Ingredient stored = ReinforceIngredients.copyNonEmpty(result);
                if (stored == null) {
                    return null;
                }
                Map<PoolKey, Ingredient> next = new HashMap<>(inputs);
                next.put(key, stored);
                updated = new Snapshot(candidates, size, Map.copyOf(next));
                // A mod may return a shared default stack. Neither it nor the pool's copy escapes.
                result = ReinforceIngredients.copyNonEmpty(stored);
            }
            if (cacheField.get(null) != candidates || candidates.size() != size || !current.getAsBoolean()) {
                return null;
            }
            if (updated != null) {
                // A competing fill or reentrant callback wins. Never overwrite its newer snapshot.
                snapshot.compareAndSet(observed, updated);
            }
            return result;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            logFailureOnce(e);
            return null;
        }
    }

    private static Ingredient build(
        Object output,
        Method isInput,
        Map<?, ?> candidates,
        boolean aggressive,
        int limit
    ) throws ReflectiveOperationException {
        int fullMatchCapacity = aggressive ? Math.min(candidates.size(), limit + 1) : candidates.size();
        List<ItemStack> fullMatches = new ArrayList<>(fullMatchCapacity);
        List<ItemStack> representatives = aggressive ? new ArrayList<>(limit) : fullMatches;
        RepresentativeItemLimiter limiter = aggressive ? new RepresentativeItemLimiter(limit) : null;
        Object group = aggressive ? new Object() : null;
        int matchingCount = 0;

        for (Object candidate : candidates.keySet()) {
            if (!(candidate instanceof Item item)) {
                return null;
            }
            ItemStack stack = item.getDefaultInstance();
            if (!Boolean.TRUE.equals(isInput.invoke(output, stack))) {
                continue;
            }
            matchingCount++;
            if (!aggressive || matchingCount <= limit + 1) {
                fullMatches.add(stack);
            }
            if (aggressive && limiter.shouldKeep(group, ItemStackRepresentativeSelector.itemKey(stack))) {
                representatives.add(stack);
            }
            if (aggressive && matchingCount > limit && representatives.size() == limit) {
                break;
            }
        }

        List<ItemStack> selected = chooseMatches(aggressive, limit, fullMatches, representatives);
        return selected.isEmpty() ? null : RecipeIngredientAccess.ofStacks(selected.stream());
    }

    static <T> List<T> chooseMatches(
        boolean aggressive,
        int limit,
        List<T> firstMatches,
        List<T> representatives
    ) {
        return aggressive && firstMatches.size() > limit ? representatives : firstMatches;
    }

    private void logFailureOnce(Throwable error) {
        if (!failureLogged.compareAndSet(false, true)) {
            return;
        }
        ModInfo.LOGGER.warn(
            "Could not build the shared Celestial Forge reinforce input pool; keeping the original recipe behavior",
            error
        );
    }

    private record Snapshot(Map<?, ?> source, int size, Map<PoolKey, Ingredient> inputs) {}

    private record PoolKey(Set<?> types, int representativeLimit) {
    }
}

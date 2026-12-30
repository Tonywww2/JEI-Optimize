package com.tonywww.jeioptimize.compat.celestialforge;

import com.google.common.collect.MapMaker;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.concurrent.ConcurrentMap;

/** One generation and resource revision. A return callback always writes to its original scope. */
public final class CelestialForgeReinforceCache {
    private static volatile CelestialForgeReinforceCache active;

    private final long generation;
    private final long revision;
    // Weak identity avoids calling a recipe's hashCode/equals under a map lock.
    private final ConcurrentMap<Object, Entry> recipes = new MapMaker().weakKeys().makeMap();
    private final CelestialForgeReinforceInputPool pool = new CelestialForgeReinforceInputPool(this::current);

    private CelestialForgeReinforceCache(long generation, long revision) {
        this.generation = generation;
        this.revision = revision;
    }

    public static synchronized void clear() {
        active = null;
    }

    public static CelestialForgeReinforceCache capture(long generation) {
        var scope = active;
        if (scope != null && generation == scope.generation && scope.current()) {
            return scope;
        }
        synchronized (CelestialForgeReinforceCache.class) {
            if (!JeiOptRuntimeState.isCurrent(generation)) {
                return null;
            }
            if (active == null || !active.current()) {
                active = new CelestialForgeReinforceCache(generation, ResourceRevision.current());
            }
            return active;
        }
    }

    private boolean current() {
        return active == this && JeiOptRuntimeState.isCurrent(generation) && ResourceRevision.current() == revision;
    }

    public Ingredient getInput(Object recipe, boolean aggressive, int limit) {
        Ingredient pooled = pool.getOrCreate(recipe, aggressive, limit);
        if (pooled != null || aggressive) {
            return pooled;
        }
        Entry entry = recipes.get(recipe);
        return entry == null ? null : read(entry.input);
    }

    public Ingredient getResult(Object recipe) {
        Entry entry = recipes.get(recipe);
        return entry == null ? null : read(entry.result);
    }

    private Ingredient read(Ingredient value) {
        Ingredient copy = ReinforceIngredients.copyNonEmpty(value);
        return current() ? copy : null;
    }

    public void putInput(Object recipe, Ingredient input) {
        Ingredient copy = current() ? ReinforceIngredients.copyNonEmpty(input) : null;
        if (copy != null && current()) {
            recipes.computeIfAbsent(recipe, ignored -> new Entry()).input = copy;
        }
    }

    public void putResult(Object recipe, Ingredient result) {
        Ingredient copy = current() ? ReinforceIngredients.copyNonEmpty(result) : null;
        if (copy != null && current()) {
            recipes.computeIfAbsent(recipe, ignored -> new Entry()).result = copy;
        }
    }

    private static final class Entry {
        volatile Ingredient input;
        volatile Ingredient result;
    }
}

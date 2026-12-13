package com.tonywww.jeioptimize.integration;

import com.tonywww.jeioptimize.runtime.JeiOptExecutors;
import com.tonywww.jeioptimize.runtime.JeiOptFilterBootstrap;
import com.tonywww.jeioptimize.runtime.JeiOptRuntimeState;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.function.Supplier;

public final class ProductiveTreesStripperToolCache {
    private static volatile Entry entry;

    private ProductiveTreesStripperToolCache() {
    }

    public static Ingredient get(Object tag, Supplier<Ingredient> factory) {
        long generation = JeiOptExecutors.currentJeiStartGeneration();
        long revision = JeiOptFilterBootstrap.resourceRevision();
        Entry cached = entry;
        if (cached != null && cached.generation == generation && cached.revision == revision && cached.tag.equals(tag)) {
            return cached.ingredient;
        }
        Ingredient ingredient = factory.get();
        synchronized (ProductiveTreesStripperToolCache.class) {
            if (ingredient != null && tag != null && JeiOptRuntimeState.isCurrent(generation)
                && JeiOptFilterBootstrap.resourceRevision() == revision) {
                entry = new Entry(generation, revision, tag, ingredient);
            }
        }
        return ingredient;
    }

    public static synchronized void clear() {
        entry = null;
    }

    private record Entry(long generation, long revision, Object tag, Ingredient ingredient) {
    }
}

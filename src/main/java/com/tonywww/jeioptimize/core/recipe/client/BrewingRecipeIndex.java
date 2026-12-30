package com.tonywww.jeioptimize.core.recipe.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.recipe.GenerationAwareRecipeIndex;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import mezz.jei.api.recipe.vanilla.IJeiBrewingRecipe;

import java.util.Collection;
import java.util.concurrent.atomic.AtomicBoolean;

public final class BrewingRecipeIndex {
    private static final GenerationAwareRecipeIndex<IJeiBrewingRecipe> INDEX =
        new GenerationAwareRecipeIndex<>();
    private static final AtomicBoolean WARNING_LOGGED = new AtomicBoolean();
    private static volatile long loggedGeneration = Long.MIN_VALUE;

    private BrewingRecipeIndex() {
    }

    public static void clear() {
        INDEX.clear(JeiOptRuntimeState.currentGeneration());
    }

    public static boolean prepare(Collection<IJeiBrewingRecipe> recipes) {
        return INDEX.prepare(
            recipes,
            JeiOptExecutors.currentJeiStartGeneration(),
            JeiOptFeatureFlags.indexedBrewingLookup()
        );
    }

    public static boolean usable(Collection<IJeiBrewingRecipe> recipes) {
        long generation = JeiOptExecutors.currentJeiStartGeneration();
        boolean usable = INDEX.usable(
            recipes,
            generation,
            JeiOptFeatureFlags.indexedBrewingLookup()
        );
        if (usable && loggedGeneration != generation) {
            loggedGeneration = generation;
            ModInfo.LOGGER.debug(
                "JEI Optimize indexed brewing lookup is active for generation {} with {} recipes",
                generation,
                recipes.size()
            );
        }
        if (!usable && INDEX.broken() && WARNING_LOGGED.compareAndSet(false, true)) {
            ModInfo.LOGGER.warn(
                "JEI Optimize brewing index fell out of step with JEI; using JEI's lookup for this lifecycle"
            );
        }
        return usable;
    }

    public static IJeiBrewingRecipe find(IJeiBrewingRecipe recipe) {
        return INDEX.find(recipe);
    }

    public static void added(Collection<IJeiBrewingRecipe> recipes, IJeiBrewingRecipe recipe) {
        INDEX.added(recipes, recipe);
    }

    public static void removed(Collection<IJeiBrewingRecipe> recipes, IJeiBrewingRecipe recipe) {
        INDEX.removed(recipes, recipe);
    }
}
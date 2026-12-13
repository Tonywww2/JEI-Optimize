package com.tonywww.jeioptimize.recipe;

import com.tonywww.jeioptimize.JeiOptimize;
import com.tonywww.jeioptimize.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.runtime.JeiOptExecutors;
import com.tonywww.jeioptimize.runtime.JeiOptRuntimeState;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
//? if neoforge {
/*import net.minecraft.world.item.crafting.RecipeHolder;
*///?}
import net.minecraft.world.item.crafting.RecipeManager;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Resolves every recipe's {@link Ingredient} contents on worker threads before JEI reads them.
 *
 * <p>Ingredient tag resolution is lazy and JEI triggers all of it during startup anyway, so doing
 * it up front in parallel is the actual saving. Workers touch nothing but {@code Recipe} and
 * {@code Ingredient} instances and every result is discarded: JEI's validation, ordering and
 * registration stay on the JEI startup thread and resume only after all chunks complete.
 *
 * <p>This deliberately never calls {@code IRecipeCategory.isHandled} off-thread. That method
 * mutates JEI's per-recipe extension cache (a plain {@code IdentityHashMap}) and invokes
 * third-party extension factories, so calling it concurrently corrupted the cache and made JEI
 * silently drop recipes it had already classified as handled.
 */
public final class VanillaRecipeWarmup {
    private static final int MIN_CHUNK_SIZE = 64;

    private VanillaRecipeWarmup() {
    }

    public static void warmUp(RecipeManager recipeManager) {
        if (recipeManager == null || !JeiOptFeatureFlags.parallelVanillaRecipes()) {
            return;
        }
        // Only the first dedicated startup thread can wait for workers. Modded ingredient
        // resolution may itself require the client thread.
        if (!JeiOptExecutors.isJeiStartThread() || JeiOptRuntimeState.hasRuntimeUnloadedOnce()) {
            return;
        }

        long generation = JeiOptExecutors.currentJeiStartGeneration();
        List<CompletableFuture<Void>> pending = new ArrayList<>();
        try {
            JeiOptExecutors.checkJeiStartActive();
            List<Recipe<?>> recipes = snapshot(recipeManager);
            int chunkCount = chunkCount(recipes.size());
            if (recipes.size() < JeiOptFeatureFlags.parallelThreshold() || chunkCount < 2) {
                return;
            }

            long startNanos = System.nanoTime();
            int chunkSize = (recipes.size() + chunkCount - 1) / chunkCount;
            for (int from = chunkSize; from < recipes.size(); from += chunkSize) {
                JeiOptExecutors.checkJeiStartActive();
                List<Recipe<?>> chunk = recipes.subList(from, Math.min(from + chunkSize, recipes.size()));
                CompletableFuture<Void> task = JeiOptExecutors.runAsync(() -> resolve(chunk, generation));
                pending.add(task);
                JeiOptRuntimeState.track(generation, task);
            }

            resolve(recipes.subList(0, chunkSize), generation);
            JeiOptExecutors.awaitJeiStartTask(CompletableFuture.allOf(pending.toArray(CompletableFuture[]::new)));

            JeiOptimize.LOGGER.info(
                "JEI Optimize pre-resolved ingredients for {} recipes across {} chunks in {} ms",
                recipes.size(),
                chunkCount,
                (System.nanoTime() - startNanos) / 1_000_000L
            );
        } catch (RuntimeException | LinkageError e) {
            JeiOptExecutors.checkJeiStartActive();
            JeiOptimize.LOGGER.warn(
                "JEI Optimize recipe ingredient pre-resolve failed; JEI baseline remains active", e);
        } finally {
            for (CompletableFuture<Void> task : pending) {
                task.cancel(false);
            }
        }
    }

    private static int chunkCount(int recipeCount) {
        return Math.max(1, Math.min(JeiOptFeatureFlags.workerThreads(), recipeCount / MIN_CHUNK_SIZE));
    }

    private static void resolve(List<Recipe<?>> recipes, long generation) {
        for (Recipe<?> recipe : recipes) {
            if (Thread.currentThread().isInterrupted() || !JeiOptRuntimeState.isCurrent(generation)) {
                return;
            }
            try {
                for (Ingredient ingredient : RecipeIngredientAccess.ingredients(recipe)) {
                    if (ingredient != null) {
                        RecipeIngredientAccess.items(ingredient);
                    }
                }
            } catch (RuntimeException | LinkageError e) {
                // Best effort: JEI re-reads the same ingredient during validation and reports there.
            }
        }
    }

    //? if forge {
    private static List<Recipe<?>> snapshot(RecipeManager recipeManager) {
        return List.copyOf(recipeManager.getRecipes());
    }
    //?} else {
    /*private static List<Recipe<?>> snapshot(RecipeManager recipeManager) {
        return recipeManager.getRecipes()
            .stream()
            .<Recipe<?>>map(RecipeHolder::value)
            .toList();
    }
    *///?}
}

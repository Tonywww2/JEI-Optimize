package com.tonywww.jeioptimize.mixin;

import com.tonywww.jeioptimize.JeiOptimize;
import com.tonywww.jeioptimize.config.JeiOptFeatureFlags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Diagnostic: times each {@code RecipeManagerInternal.addRecipes(type, list)} call so we can see the
 * per-recipe-type indexing cost and count during the "Registering recipes" phase. Gated by pluginTiming.
 */
@Pseudo
@Mixin(targets = "mezz.jei.library.recipes.RecipeManagerInternal", remap = false)
public abstract class RecipeAddTimingMixin {
    @Unique
    private static final ThreadLocal<Runnable> jeiopt$finishAddRecipesTiming = new ThreadLocal<>();

    @Inject(method = "addRecipes", at = @At("HEAD"))
    private void jeiopt$addRecipesStart(mezz.jei.api.recipe.RecipeType<?> recipeType, List<?> recipes,
        //? if >=26.1 {
        /*net.minecraft.util.context.ContextMap contextMap,
        *///?}
        CallbackInfo callbackInfo) {
        if (!JeiOptFeatureFlags.pluginTiming()) {
            jeiopt$finishAddRecipesTiming.remove();
            return;
        }
        // JEI's optimized bytecode may reuse argument slots before RETURN. Snapshot here.
        String recipeUid = recipeType == null ? "null" : recipeType.getUid().toString();
        int recipeCount = recipes == null ? 0 : recipes.size();
        long start = System.nanoTime();
        jeiopt$finishAddRecipesTiming.set(() -> JeiOptimize.LOGGER.info(
            "JEI Optimize addRecipes index: {} size={} in {} ms",
            recipeUid,
            recipeCount,
            (System.nanoTime() - start) / 1_000_000L
        ));
    }

    @Inject(method = "addRecipes", at = @At("RETURN"))
    private void jeiopt$addRecipesEnd(CallbackInfo callbackInfo) {
        Runnable finish = jeiopt$finishAddRecipesTiming.get();
        jeiopt$finishAddRecipesTiming.remove();
        if (finish != null) {
            finish.run();
        }
    }
}

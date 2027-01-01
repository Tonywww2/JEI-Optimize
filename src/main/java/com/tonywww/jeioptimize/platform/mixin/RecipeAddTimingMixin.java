package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.diagnostics.client.RecipeWork;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Diagnostic: times each {@code RecipeManagerInternal.addRecipes(type, list)} call so we can see the
 * per-recipe-type indexing cost and count during the "Registering recipes" phase. The JFR probe and the human-readable timing log are independent.
 */
@Pseudo
@Mixin(targets = "mezz.jei.library.recipes.RecipeManagerInternal", remap = false)
public abstract class RecipeAddTimingMixin {
    @Inject(method = "addRecipes", at = @At("HEAD"))
    private void jeiopt$addRecipesStart(mezz.jei.api.recipe.RecipeType<?> recipeType, List<?> recipes,
        //? if >=26.1 {
        /*net.minecraft.util.context.ContextMap contextMap,
        *///?}
        CallbackInfo callbackInfo, @Share("recipeTimer") LocalRef<Runnable> timer) {
        boolean log = JeiOptFeatureFlags.pluginTiming();
        if (!log && !StartupProfile.active()) {
            timer.set(null);
            return;
        }
        // JEI's optimized bytecode may reuse argument slots before RETURN. Snapshot here.
        String recipeUid = recipeType == null ? "null" : recipeType.getUid().toString();
        int recipeCount = recipes == null ? 0 : recipes.size();
        long start = System.nanoTime();
        RecipeWork batch = RecipeWork.begin(recipeUid, recipeCount);
        timer.set(() -> {
            if (batch != null) batch.close();
            if (log) ModInfo.LOGGER.info("JEI Optimize addRecipes index: {} size={} in {} ms",
                recipeUid, recipeCount, (System.nanoTime() - start) / 1_000_000L);
        });
    }

    @Inject(method = "addRecipes", at = @At("RETURN"))
    private void jeiopt$addRecipesEnd(CallbackInfo callbackInfo, @Share("recipeTimer") LocalRef<Runnable> timer) {
        Runnable finish = timer.get();
        if (finish != null) {
            finish.run();
        }
    }
}

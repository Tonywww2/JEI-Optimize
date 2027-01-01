package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.core.diagnostics.client.RecipeWork;
import com.tonywww.jeioptimize.platform.jei.selection.RecipeTraceContract;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "mezz.jei.library.recipes.RecipeManagerInternal", remap = false)
public abstract class RecipeEntryMixin {
    @Inject(method = { "addRecipe" + RecipeTraceContract.LEGACY, "addRecipe" + RecipeTraceContract.EXACT,
        "addRecipe" + RecipeTraceContract.MODERN }, at = @At("HEAD"), require = 1, allow = 1)
    private void jet$beginEntry(mezz.jei.api.recipe.category.IRecipeCategory<?> category, Object recipe,
                                 java.util.Set<?> hidden,
                                 //? if >=26.1 {
                                 /*net.minecraft.util.context.ContextMap context,
                                 *///?}
                                 CallbackInfoReturnable<?> ci,
                                 @Share("jetEntry") LocalRef<RecipeWork.Entry> entry) {
        entry.set(RecipeWork.entry(recipe));
    }

    @Inject(method = { "addRecipe" + RecipeTraceContract.LEGACY, "addRecipe" + RecipeTraceContract.EXACT,
        "addRecipe" + RecipeTraceContract.MODERN }, at = @At("RETURN"), require = 1)
    private void jet$endEntry(CallbackInfoReturnable<?> ci, @Share("jetEntry") LocalRef<RecipeWork.Entry> entry) {
        if (entry.get() != null) entry.get().accepted(ci.getReturnValue());
    }
}

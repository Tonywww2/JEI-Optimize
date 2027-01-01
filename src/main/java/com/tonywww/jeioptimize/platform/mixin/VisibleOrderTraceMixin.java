package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;
import com.tonywww.jeioptimize.platform.jei.selection.RecipeTraceContract;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "mezz.jei.gui.ingredients.IngredientFilter", remap = false)
public abstract class VisibleOrderTraceMixin {
    @Inject(method = "getFilteredIngredients" + RecipeTraceContract.FILTER, at = @At("HEAD"), require = 1)
    private void jet$beginVisible(CallbackInfoReturnable<?> ci) {
        StartupTrace.beginVisible();
    }

    // The existing sequential map already has the typed element in encounter order, before type filtering.
    @Inject(method = {
        "lambda$getFilteredIngredients$1" + RecipeTraceContract.ELEMENT,
        "lambda$getFilteredIngredients$4" + RecipeTraceContract.ELEMENT,
        "lambda$getFilteredIngredients$2" + RecipeTraceContract.ELEMENT,
        "lambda$getFilteredIngredients$5" + RecipeTraceContract.ELEMENT,
        "lambda$getFilteredIngredients$0" + RecipeTraceContract.ELEMENT
    }, at = @At("HEAD"), require = 1, allow = 1)
    private static void jet$visible(IIngredientType<?> filter, ITypedIngredient<?> typed, CallbackInfoReturnable<?> ci) {
        StartupTrace.visible(typed);
    }
}

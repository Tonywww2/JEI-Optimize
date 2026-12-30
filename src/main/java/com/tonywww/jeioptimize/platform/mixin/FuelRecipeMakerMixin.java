package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.recipe.FuelRecipeCompactor;
import mezz.jei.api.recipe.vanilla.IJeiFuelingRecipe;
import mezz.jei.api.runtime.IIngredientManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Pseudo
@Mixin(targets = "mezz.jei.library.plugins.vanilla.cooking.fuel.FuelRecipeMaker", remap = false)
public abstract class FuelRecipeMakerMixin {
    // Optimized JEI builds may reuse the ingredient manager's argument slot before RETURN.
    @Inject(
        //? if >=26.1 {
        /*method = "getFuelRecipes(Lmezz/jei/api/runtime/IIngredientManager;Lnet/minecraft/world/item/crafting/RecipeType;)Ljava/util/List;",
        *///?} else {
        method = "getFuelRecipes(Lmezz/jei/api/runtime/IIngredientManager;)Ljava/util/List;",
        //?}
        at = @At("HEAD")
    )
    private static void jeiOptimize$captureFuelIngredientManager(
        IIngredientManager ingredientManager,
        //? if >=26.1 {
        /*net.minecraft.world.item.crafting.RecipeType<?> recipeType,
        *///?}
        CallbackInfoReturnable<List<IJeiFuelingRecipe>> callbackInfo,
        @Share("fuelManager") LocalRef<IIngredientManager> captured
    ) {
        captured.set(JeiOptFeatureFlags.compactFuelRecipes() ? ingredientManager : null);
    }

    @Inject(
        //? if >=26.1 {
        /*method = "getFuelRecipes(Lmezz/jei/api/runtime/IIngredientManager;Lnet/minecraft/world/item/crafting/RecipeType;)Ljava/util/List;",
        *///?} else {
        method = "getFuelRecipes(Lmezz/jei/api/runtime/IIngredientManager;)Ljava/util/List;",
        //?}
        at = @At("RETURN"),
        cancellable = true
    )
    private static void jeiOptimize$compactFuelRecipes(CallbackInfoReturnable<List<IJeiFuelingRecipe>> callbackInfo,
        @Share("fuelManager") LocalRef<IIngredientManager> captured) {
        IIngredientManager ingredientManager = captured.get();
        if (ingredientManager != null) {
            callbackInfo.setReturnValue(FuelRecipeCompactor.compact(callbackInfo.getReturnValue(), ingredientManager));
        }
    }
}

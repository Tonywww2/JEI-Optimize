package com.tonywww.jeioptimize.platform.mixin.compat.mekanism;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.tonywww.jeioptimize.compat.mekanism.MekanismNutritionalRecipeCompactor;
import mezz.jei.api.registration.IRecipeRegistration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Map;

/**
 * NeoForge 1.21.1 releases build one Nutritional Liquifier recipe per food, keyed by a synthetic ID, and
 * register the map with JEI from the plugin's recipe callback.
 */
@Pseudo
@Mixin(targets = "mekanism.client.recipe_viewer.jei.MekanismJEI", remap = false)
public abstract class MekanismJeiLiquificationMixin {
    @WrapOperation(
        method = "registerRecipes(Lmezz/jei/api/registration/IRecipeRegistration;)V",
        at = @At(
            value = "INVOKE",
            target = "Lmekanism/client/recipe_viewer/RecipeViewerUtils;getLiquificationRecipes()Ljava/util/Map;"
        ),
        require = 1
    )
    private Map<?, ?> jeiOptimize$compactLiquificationRecipes(
        Operation<Map<?, ?>> original,
        @Local(argsOnly = true) IRecipeRegistration registration
    ) {
        return MekanismNutritionalRecipeCompactor.compactLiquification(
            original.call(),
            registration.getIngredientManager()
        );
    }
}

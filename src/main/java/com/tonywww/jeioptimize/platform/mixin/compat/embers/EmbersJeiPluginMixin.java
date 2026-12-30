package com.tonywww.jeioptimize.platform.mixin.compat.embers;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.compat.embers.client.EmbersDawnstoneAnvilCompactor;
import mezz.jei.api.registration.IRecipeRegistration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Pseudo
@Mixin(targets = "com.rekindled.embers.compat.jei.JEIPlugin", remap = false)
public abstract class EmbersJeiPluginMixin {
    @WrapOperation(
        method = "addRecipes",
        at = @At(
            value = "INVOKE",
            target = "Lmezz/jei/api/registration/IRecipeRegistration;addRecipes(Lmezz/jei/api/recipe/RecipeType;Ljava/util/List;)V"
        )
    )
    private static <T> void jeiOptimize$compactDawnstoneAnvilRecipes(
        IRecipeRegistration registration,
        mezz.jei.api.recipe.RecipeType<T> recipeType,
        List<T> recipes,
        Operation<Void> original
    ) {
        @SuppressWarnings("unchecked")
        List<T> compacted = (List<T>) EmbersDawnstoneAnvilCompactor.compact(
            recipes,
            registration.getIngredientManager()
        );
        original.call(registration, recipeType, compacted);
    }
}
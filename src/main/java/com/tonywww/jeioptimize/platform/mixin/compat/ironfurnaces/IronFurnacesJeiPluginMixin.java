package com.tonywww.jeioptimize.platform.mixin.compat.ironfurnaces;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.compat.ironfurnaces.client.IronFurnacesGeneratorCompactor;
import mezz.jei.api.registration.IRecipeRegistration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Pseudo
@Mixin(targets = "ironfurnaces.jei.IronFurnacesJEIPlugin", remap = false)
public abstract class IronFurnacesJeiPluginMixin {
    @WrapOperation(
        method = "registerRecipes",
        at = @At(
            value = "INVOKE",
            target = "Lmezz/jei/api/registration/IRecipeRegistration;addRecipes(Lmezz/jei/api/recipe/RecipeType;Ljava/util/List;)V"
        ),
        require = 1
    )
    private <T> void jeiOptimize$compactGeneratorRecipes(
        IRecipeRegistration registration,
        mezz.jei.api.recipe.RecipeType<T> recipeType,
        List<T> recipes,
        Operation<Void> original
    ) {
        @SuppressWarnings("unchecked")
        List<T> compacted = (List<T>) IronFurnacesGeneratorCompactor.compact(
            recipes,
            registration.getIngredientManager()
        );
        original.call(registration, recipeType, compacted);
    }
}
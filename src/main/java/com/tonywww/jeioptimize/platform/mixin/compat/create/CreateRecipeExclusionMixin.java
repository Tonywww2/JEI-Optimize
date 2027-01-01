package com.tonywww.jeioptimize.platform.mixin.compat.create;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.platform.compat.create.CreateRecipeExclusions;
import net.minecraft.world.item.crafting.Recipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Iterator;
import java.util.List;

@Pseudo
@Mixin(targets = "com.simibubi.create.compat.jei.CreateJEI$CategoryBuilder", remap = false)
public abstract class CreateRecipeExclusionMixin {
    @ModifyExpressionValue(method = {
        "lambda$removeRecipes$15(Ljava/util/function/Supplier;Ljava/util/List;)V",
        "lambda$addTypedRecipesExcluding$13(Ljava/util/function/Supplier;Ljava/util/function/Supplier;Ljava/util/List;)V"
    }, at = @At(value = "INVOKE", target = "Lcom/simibubi/create/compat/jei/CreateJEI;"
        + "getTypedRecipes(Lnet/minecraft/world/item/crafting/RecipeType;)Ljava/util/List;"),
        require = 2, allow = 2)
    private static List<Recipe<?>> jet$indexExclusions(List<Recipe<?>> recipes) {
        return JeiOptFeatureFlags.enabled() ? CreateRecipeExclusions.prepare(recipes) : recipes;
    }

    @WrapOperation(method = {
        "lambda$removeRecipes$14(Ljava/util/List;Lnet/minecraft/world/item/crafting/Recipe;)Z",
        "lambda$addTypedRecipesExcluding$12(Ljava/util/List;Ljava/util/List;Lnet/minecraft/world/item/crafting/Recipe;)V"
    }, at = @At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;"),
        require = 2, allow = 2)
    private static Iterator<Recipe<?>> jet$excludeCandidates(List<Recipe<?>> recipes, Operation<Iterator<Recipe<?>>> original,
        @Local(argsOnly = true) Recipe<?> recipe) {
        return recipes instanceof CreateRecipeExclusions<?> ? CreateRecipeExclusions.candidates(recipes, recipe)
            : original.call(recipes);
    }
}

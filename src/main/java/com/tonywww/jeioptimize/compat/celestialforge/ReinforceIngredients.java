package com.tonywww.jeioptimize.compat.celestialforge;

import com.tonywww.jeioptimize.platform.recipe.RecipeIngredientAccess;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.Arrays;

final class ReinforceIngredients {
    private ReinforceIngredients() {}

    static Ingredient copyNonEmpty(Ingredient ingredient) {
        if (ingredient == null || !RecipeIngredientAccess.canFlatten(ingredient)) {
            return null;
        }
        ItemStack[] items = RecipeIngredientAccess.items(ingredient);
        if (items.length == 0) {
            return null;
        }
        return RecipeIngredientAccess.ofStacks(Arrays.stream(items).map(ItemStack::copy));
    }
}

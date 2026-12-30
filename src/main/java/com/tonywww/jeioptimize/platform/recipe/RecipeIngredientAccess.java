package com.tonywww.jeioptimize.platform.recipe;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
//? if neoforge {
/*import net.minecraft.world.item.crafting.RecipeHolder;
*///?}
import net.minecraft.world.item.crafting.RecipeManager;

import java.util.List;
import java.util.stream.Stream;

public final class RecipeIngredientAccess {
    private RecipeIngredientAccess() { }

    public static boolean canFlatten(Ingredient ingredient) {
        //? if >=26.1 {
        /*return !ingredient.isCustom();
        *///?} else {
        return true;
        //?}
    }

    public static ItemStack[] items(Ingredient ingredient) {
        //? if >=26.1 {
        /*// Item-only compaction cannot preserve a custom ingredient's predicate or components.
        // Let the caller retain its original recipes instead of approximating that predicate.
        if (!canFlatten(ingredient)) {
            throw new IllegalArgumentException("Custom ingredient cannot be compacted into item alternatives");
        }
        return ingredient.items().map(ItemStack::new).toArray(ItemStack[]::new);
        *///?} else {
        return ingredient.getItems();
        //?}
    }

    public static Ingredient ofStacks(Stream<ItemStack> stacks) {
        //? if >=26.1 {
        /*return Ingredient.of(stacks.map(ItemStack::getItem));
        *///?} else {
        return Ingredient.of(stacks);
        //?}
    }

    public static List<Ingredient> ingredients(Recipe<?> recipe) {
        //? if >=26.1 {
        /*return recipe.placementInfo().ingredients();
        *///?} else {
        return recipe.getIngredients();
        //?}
    }

    /** Preserve the full data in addition to JEI's recipe UID when grouping fuels. */
    public static Object stackData(ItemStack stack) {
        //? if forge {
        return stack.getTag();
        //?} else {
        /*return stack.getComponentsPatch();
        *///?}
    }

    public static Object legacyRecipeId(Object recipe, String missing) throws ReflectiveOperationException {
        //? if forge {
        if (recipe instanceof Recipe<?> minecraftRecipe) {
            return minecraftRecipe.getId();
        }
        //?}
        throw new ReflectiveOperationException(missing);
    }

    //? if forge {
    public static List<Recipe<?>> snapshot(RecipeManager recipeManager) {
        return List.copyOf(recipeManager.getRecipes());
    }
    //?} else {
    /*public static List<Recipe<?>> snapshot(RecipeManager recipeManager) {
        return recipeManager.getRecipes()
            .stream()
            .<Recipe<?>>map(RecipeHolder::value)
            .toList();
    }
    *///?}
}

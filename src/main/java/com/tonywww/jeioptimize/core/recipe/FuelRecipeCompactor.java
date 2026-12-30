package com.tonywww.jeioptimize.core.recipe;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.platform.recipe.JeiIngredientUid;
import com.tonywww.jeioptimize.platform.recipe.RecipeIngredientAccess;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.recipe.vanilla.IJeiFuelingRecipe;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.library.plugins.vanilla.cooking.fuel.FuelingRecipe;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class FuelRecipeCompactor {
    record FuelInput(Object uid, Object item, int count, Object data) {
    }

    private FuelRecipeCompactor() {
    }

    public static List<IJeiFuelingRecipe> compact(
        List<IJeiFuelingRecipe> recipes,
        IIngredientManager ingredientManager
    ) {
        if (!JeiOptFeatureFlags.compactFuelRecipes() || recipes == null || recipes.size() < 2) {
            return recipes;
        }

        try {
            IIngredientHelper<ItemStack> helper = ingredientManager.getIngredientHelper(VanillaTypes.ITEM_STACK);
            Map<Integer, Map<FuelInput, ItemStack>> inputsByBurnTime = new LinkedHashMap<>();
            int originalInputCount = 0;

            for (IJeiFuelingRecipe recipe : recipes) {
                if (recipe == null) {
                    return recipes;
                }
                int burnTime = recipe.getBurnTime();
                List<ItemStack> recipeInputs = recipe.getInputs();
                if (burnTime <= 0 || recipeInputs == null || recipeInputs.isEmpty()) {
                    return recipes;
                }
                Map<FuelInput, ItemStack> inputs = inputsByBurnTime.computeIfAbsent(burnTime, ignored -> new LinkedHashMap<>());
                for (ItemStack stack : recipeInputs) {
                    if (stack == null || stack.isEmpty()) {
                        return recipes;
                    }
                    originalInputCount++;
                    Object uid = JeiIngredientUid.recipe(helper, stack);
                    if (uid == null) {
                        return recipes;
                    }
                    // JEI recipe UIDs may intentionally omit the count and custom data.
                    Object data = RecipeIngredientAccess.stackData(stack);
                    inputs.putIfAbsent(new FuelInput(uid, stack.getItem(), stack.getCount(), data), stack);
                }
            }

            List<IJeiFuelingRecipe> compacted = new ArrayList<>(inputsByBurnTime.size());
            int compactedInputCount = 0;
            for (Map.Entry<Integer, Map<FuelInput, ItemStack>> entry : inputsByBurnTime.entrySet()) {
                List<ItemStack> inputs = List.copyOf(entry.getValue().values());
                compactedInputCount += inputs.size();
                compacted.add(new FuelingRecipe(inputs, entry.getKey()));
            }

            ModInfo.LOGGER.debug(
                "JEI Optimize compacted fuel recipes from {} pages / {} inputs to {} pages / {} unique inputs",
                recipes.size(),
                originalInputCount,
                compacted.size(),
                compactedInputCount
            );
            return List.copyOf(compacted);
        } catch (RuntimeException | LinkageError error) {
            ModInfo.LOGGER.warn("Could not compact JEI fuel recipes; keeping the original recipes", error);
            return recipes;
        }
    }
}
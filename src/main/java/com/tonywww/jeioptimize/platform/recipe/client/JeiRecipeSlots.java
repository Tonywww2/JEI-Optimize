package com.tonywww.jeioptimize.platform.recipe.client;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.recipe.RecipeIngredientRole;

/** Keep the version-specific catalyst role in the JEI layout adapter. */
public final class JeiRecipeSlots {
    private JeiRecipeSlots() {}

    public static IRecipeSlotBuilder addCatalyst(IRecipeLayoutBuilder builder, int x, int y) {
        return builder.addSlot(RecipeIngredientRole.CATALYST, x, y);
    }
}

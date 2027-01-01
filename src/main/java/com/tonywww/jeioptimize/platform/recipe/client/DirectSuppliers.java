package com.tonywww.jeioptimize.platform.recipe.client;

//? if >=26.1 {
/*import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.diagnostics.client.RecipeWork;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.ICraftingGridHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.library.focus.FocusGroup;
import mezz.jei.library.gui.helpers.CraftingGridHelper;
import mezz.jei.library.gui.recipes.supplier.builder.IngredientSupplierBuilder;
import mezz.jei.library.plugins.vanilla.cooking.BlastingCategory;
import mezz.jei.library.plugins.vanilla.cooking.FurnaceSmeltingCategory;
import mezz.jei.library.plugins.vanilla.cooking.SmokingCategory;
import mezz.jei.library.plugins.vanilla.crafting.CraftingCategoryExtension;
import net.minecraft.core.HolderSet;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.SmokingRecipe;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;

import java.util.List;
import java.util.Optional;
*///?}

/** Only the JEI supplier builder qualifies. Both paths keep the current context, native converters and UID writers. */
public final class DirectSuppliers {
    private DirectSuppliers() {}

    //? if >=26.1 {
    /*private static final boolean SUPPORTED = supported();
    private static final boolean ENABLED = SUPPORTED && Boolean.getBoolean("jet.experimentalDirectSuppliers")
        && !Boolean.getBoolean("jet.disableNextGeneration");
    private static final boolean CRAFT = ENABLED && !Boolean.getBoolean("jet.disableDirectCrafting");
    private static final boolean COOK = ENABLED && !Boolean.getBoolean("jet.disableDirectCooking");

    private static boolean supported() {
        try {
            return net.neoforged.fml.ModList.get().getModContainerById("jei")
                .map(c -> c.getModInfo().getVersion().toString()).filter("29.43.0.106"::equals).isPresent();
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    public static boolean supplier(IRecipeLayoutBuilder layout, IFocusGroup focus) {
        return layout != null && layout.getClass() == IngredientSupplierBuilder.class && focus == FocusGroup.EMPTY;
    }

    private static boolean ordinary(Ingredient ingredient) {
        if (ingredient == null || ingredient.isCustom()) return false;
        var values = ingredient.getValues();
        return values != null && (values.getClass() == HolderSet.Direct.class || values.getClass() == HolderSet.Named.class);
    }

    private static final Class<?> ARRAYS_LIST = java.util.Arrays.asList(0).getClass();
    private static final Class<?> ONE_OR_TWO = List.of(0).getClass();
    private static final Class<?> LIST_N = List.of().getClass();

    private static boolean standardList(List<?> values) {
        if (values == null) return false;
        Class<?> type = values.getClass();
        return type == java.util.ArrayList.class || type == LIST_N || type == ONE_OR_TWO || type == ARRAYS_LIST;
    }

    public static String craftingPath(Object extension, RecipeHolder<?> holder, ICraftingGridHelper grid,
                                      List<Ingredient> shapeless) {
        if (!SUPPORTED) return "craftVersion";
        if (extension == null || extension.getClass() != CraftingCategoryExtension.class) return "craftExtension";
        if (grid != CraftingGridHelper.INSTANCE) return "craftGrid";
        Object value = holder.value();
        if (value.getClass() == ShapedRecipe.class) {
            List<Optional<Ingredient>> ingredients = ((ShapedRecipe) value).getIngredients();
            if (!standardList(ingredients)) return "craftContainer";
            for (int i = 0; i < ingredients.size(); i++) {
                Optional<Ingredient> ingredient = ingredients.get(i);
                if (ingredient == null || ingredient.isPresent() && !ordinary(ingredient.get())) return "craftIngredient";
            }
        } else if (value.getClass() == ShapelessRecipe.class) {
            if (!standardList(shapeless)) return "craftContainer";
            for (int i = 0; i < shapeless.size(); i++) if (!ordinary(shapeless.get(i))) return "craftIngredient";
        } else return "craftOtherRecipe";
        return CRAFT ? "craftDirect" : "craftControl";
    }

    public static boolean craft(RecipeHolder<?> holder, IRecipeLayoutBuilder layout, ICraftingGridHelper grid) {
        // The standard extension otherwise reads the same factory for output, inputs, width and height.
        var display = holder.value().display().getFirst();
        if (display instanceof ShapedCraftingRecipeDisplay shaped) {
            grid.createAndSetOutputs(layout, shaped.result());
            grid.createAndSetIngredientsFromDisplays(layout, shaped.ingredients(), shaped.width(), shaped.height());
        } else if (display instanceof ShapelessCraftingRecipeDisplay shapeless) {
            grid.createAndSetOutputs(layout, shapeless.result());
            grid.createAndSetIngredientsFromDisplays(layout, shapeless.ingredients(), 0, 0);
        } else {
            return false; // no writes yet
        }
        return true;
    }

    public static String cookingPath(Object category, Object value, ItemStackTemplate result) {
        if (!SUPPORTED) return "cookVersion";
        Class<?> recipe = value.getClass();
        Class<?> impl = category.getClass();
        if (!(recipe == SmeltingRecipe.class && impl == FurnaceSmeltingCategory.class
            || recipe == SmokingRecipe.class && impl == SmokingCategory.class
            || recipe == BlastingRecipe.class && impl == BlastingCategory.class)) return "cookOtherRecipe";
        if (result == null) return "cookResult";
        if (!ordinary(((AbstractCookingRecipe) value).input())) return "cookIngredient";
        return COOK ? "cookDirect" : "cookControl";
    }

    public static void cook(IRecipeLayoutBuilder layout, AbstractCookingRecipe value, ItemStackTemplate result) {
        // Only the inspected vanilla furnace display factory with AnyFuel and no fuel remainder.
        SlotDisplay input = value.input().display();
        SlotDisplay output = new SlotDisplay.ItemStackSlotDisplay(result);
        layout.addSlot(RecipeIngredientRole.INPUT).add(input);
        layout.addSlot(RecipeIngredientRole.RENDER_ONLY).add(SlotDisplay.AnyFuel.INSTANCE);
        layout.addSlot(RecipeIngredientRole.OUTPUT).add(output);
    }

    public static long start() {
        return StartupProfile.active() ? System.nanoTime() : 0;
    }

    public static void record(long started, String reason) {
        if (started != 0) RecipeWork.path(reason, System.nanoTime() - started);
    }
    *///?}
}

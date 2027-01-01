package com.tonywww.jeioptimize.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

//? if >=26.1 {
/*import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.core.diagnostics.client.StageCosts;
import com.tonywww.jeioptimize.platform.jei.selection.DirectSupplierContract;
import com.tonywww.jeioptimize.platform.recipe.client.DirectSuppliers;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.ICraftingGridHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.ICraftingCategoryExtension;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
*///?}

public final class DirectSupplierMixin {
    private DirectSupplierMixin() {}

    @Pseudo
    @Mixin(targets = "net.minecraft.world.item.crafting.ShapelessRecipe", remap = false)
    public interface ShapelessInputs {
        //? if >=26.1 {
        /*@Accessor("ingredients")
        List<Ingredient> jet$ingredients();
        *///?}
    }

    @Pseudo
    @Mixin(targets = "net.minecraft.world.item.crafting.SingleItemRecipe", remap = false)
    public interface CookingResult {
        //? if >=26.1 {
        /*@Accessor("result")
        ItemStackTemplate jet$result();
        *///?}
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.plugins.vanilla.crafting.CraftingRecipeCategory", remap = false)
    public abstract static class Crafting {
        //? if >=26.1 {
        /*@WrapOperation(method = DirectSupplierContract.SET, at = @At(value = "INVOKE", target = DirectSupplierContract.FILL),
            require = 1, allow = 1)
        private void jet$crafting(ICraftingCategoryExtension<?> extension, RecipeHolder<?> recipe, IRecipeLayoutBuilder layout,
                                  ICraftingGridHelper grid, IFocusGroup focus, Operation<Void> original) {
            if (!DirectSuppliers.supplier(layout, focus)) {
                original.call(extension, recipe, layout, grid, focus);
                return;
            }
            long start = DirectSuppliers.start();
            String path;
            try {
                var inputs = recipe.value() instanceof ShapelessInputs view ? view.jet$ingredients() : null;
                path = DirectSuppliers.craftingPath(extension, recipe, grid, inputs);
            } catch (RuntimeException | LinkageError unavailable) {
                path = "craftGuard";
            }
            int token = StageCosts.start(StageCosts.Part.EXTENSION);
            try {
                if ("craftDirect".equals(path)) {
                    if (DirectSuppliers.craft(recipe, layout, grid)) return;
                    path = "craftDisplay";
                }
                original.call(extension, recipe, layout, grid, focus);
            } finally {
                StageCosts.end(token);
                DirectSuppliers.record(start, path);
                if (start != 0 && "silentgear".equals(recipe.id().identifier().getNamespace())) {
                    DirectSuppliers.record(start, "silentGearCraft");
                }
            }
        }
        *///?}
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.util.IngredientSupplierHelper", remap = false)
    public abstract static class Cooking {
        //? if >=26.1 {
        /*@WrapOperation(method = DirectSupplierContract.SUPPLIER,
            at = @At(value = "INVOKE", target = DirectSupplierContract.LAYOUT_CALL), require = 1, allow = 1)
        private static void jet$cooking(IRecipeCategory<?> category, IRecipeLayoutBuilder layout, Object recipe,
                                        IFocusGroup focus, Operation<Void> original) {
            if (!(recipe instanceof RecipeHolder<?> holder) || !(holder.value() instanceof AbstractCookingRecipe cooking)
                || !DirectSuppliers.supplier(layout, focus)) {
                original.call(category, layout, recipe, focus);
                return;
            }
            long start = DirectSuppliers.start();
            ItemStackTemplate result = null;
            String path;
            try {
                result = cooking instanceof CookingResult view ? view.jet$result() : null;
                path = DirectSuppliers.cookingPath(category, cooking, result);
            } catch (RuntimeException | LinkageError unavailable) {
                path = "cookGuard";
            }
            boolean direct = "cookDirect".equals(path);
            int token = StageCosts.start(direct ? StageCosts.Part.DIRECT : StageCosts.Part.ORIGINAL);
            try {
                if (direct) DirectSuppliers.cook(layout, cooking, result);
                else original.call(category, layout, recipe, focus);
            } finally {
                StageCosts.end(token);
                DirectSuppliers.record(start, path);
            }
        }
        *///?}
    }
}

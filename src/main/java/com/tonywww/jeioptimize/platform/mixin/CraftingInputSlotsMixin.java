package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.core.recipe.CraftingInputSlots;
import com.tonywww.jeioptimize.platform.jei.selection.RecipeCollectionContract;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.IRecipeSlotBuilder;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.library.gui.helpers.CraftingGridHelper;
import mezz.jei.library.gui.recipes.supplier.builder.IngredientSupplierBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/** Never change a displayed grid or a plugin's custom layout builder. */
public final class CraftingInputSlotsMixin {
    private CraftingInputSlotsMixin() {}

    @Pseudo
    @Mixin(targets = "mezz.jei.library.gui.helpers.CraftingGridHelper", remap = false)
    public abstract static class Legacy {
        //? if forge {
        @Inject(method = "createAndSetInputs" + RecipeCollectionContract.LEGACY_INPUTS,
            at = @At("HEAD"), cancellable = true, require = 1, allow = 1, remap = false)
        private <T> void jet$sharedInputs(IRecipeLayoutBuilder builder, IIngredientType<T> type, List<List<T>> ingredients,
                                        int width, int height, CallbackInfoReturnable<List<IRecipeSlotBuilder>> cir) {
            if (builder == null || builder.getClass() != IngredientSupplierBuilder.class
                || (Object) this != CraftingGridHelper.INSTANCE) {
                return;
            }
            if (width <= 0 || height <= 0) {
                builder.setShapeless();
            }
            // JEI 15.20 caches one builder per role and ignores both position and background.
            IRecipeSlotBuilder input = builder.addSlot(RecipeIngredientRole.INPUT, 1, 1).setStandardSlotBackground();
            var slots = new ArrayList<IRecipeSlotBuilder>(9);
            for (int i = 0; i < 9; i++) {
                slots.add(input);
            }
            CraftingGridHelper.INSTANCE.setInputs(slots, type, ingredients, width, height);
            cir.setReturnValue(slots);
        }
        //?}
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.gui.helpers.CraftingGridHelper", remap = false)
    public abstract static class Modern {
        @WrapOperation(method = {
            "createAndSetIngredients" + RecipeCollectionContract.INGREDIENTS,
            //? if >=26.1 {
            /*"createAndSetIngredientsFromDisplays" + RecipeCollectionContract.INGREDIENTS,
            *///?}
        }, at = @At(value = "INVOKE", target = "Lmezz/jei/library/gui/helpers/CraftingGridHelper;"
            + "createInputSlots" + RecipeCollectionContract.CREATE), remap = false,
            //? if >=26.1 {
            /*require = 2, allow = 2)
            *///?} else {
            require = 1, allow = 1)
            //?}
        private List<IRecipeSlotBuilder> jet$privateGrid(IRecipeLayoutBuilder builder, int width, int height,
                                                         Operation<List<IRecipeSlotBuilder>> original) {
            if (builder == null || builder.getClass() != IngredientSupplierBuilder.class
                || (Object) this != CraftingGridHelper.INSTANCE || width > 3 || height > 3) {
                return original.call(builder, width, height);
            }
            if (width <= 0 || height <= 0) {
                builder.setShapeless();
            }
            //? if forge {
            return new CraftingInputSlots<>(i -> builder.addSlot(RecipeIngredientRole.INPUT, 1 + 18 * (i % 3), 1 + 18 * (i / 3))
                .setStandardSlotBackground());
            //?} else {
            /*return new CraftingInputSlots<>(i -> builder.addInputSlot(1 + 18 * (i % 3), 1 + 18 * (i / 3))
                .setStandardSlotBackground());
            *///?}
        }
    }
}

package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.recipe.RoleIngredients;
import com.tonywww.jeioptimize.platform.jei.selection.RecipeCollectionContract;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.library.gui.recipes.supplier.builder.IngredientSlotBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** After the plugin has filled every slot, replace only JEI's null-filtering flatMap. */
@Pseudo
@Mixin(targets = "mezz.jei.library.gui.recipes.supplier.builder.IngredientSupplierBuilder", remap = false)
public abstract class RoleIngredientCollectionMixin {
    @Inject(method = {
        "lambda$buildIngredientSupplier$2" + RecipeCollectionContract.FLATTEN,
        "lambda$buildIngredientSupplier$0" + RecipeCollectionContract.FLATTEN
    }, at = @At("HEAD"), cancellable = true, require = 1, allow = 1, remap = false)
    private static void jet$collectRole(Map<RecipeIngredientRole, List<?>> output, RecipeIngredientRole role,
                                         List<IngredientSlotBuilder> slots, CallbackInfo ci) {
        if (slots.getClass() != ArrayList.class) {
            return;
        }
        for (int i = 0, n = slots.size(); i < n; i++) {
            if (slots.get(i) == null || slots.get(i).getClass() != IngredientSlotBuilder.class) {
                return;
            }
        }
        // The original builder independently collects focus links, including their empty positions.
        //? if >=26.1 {
        /*output.put(role, RoleIngredients.collect(slots, IngredientSlotBuilder::getAllSlotIngredients));
        *///?} else {
        output.put(role, RoleIngredients.collect(slots, IngredientSlotBuilder::getAllIngredients));
        //?}
        ci.cancel();
    }
}

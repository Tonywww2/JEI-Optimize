package com.tonywww.jeioptimize.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
//? if <26.1 {
import com.tonywww.jeioptimize.core.index.SortKeys;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.common.config.IClientConfig;
import mezz.jei.common.config.IngredientSortStage;
import mezz.jei.gui.config.IngredientTypeSortingConfig;
import mezz.jei.gui.config.ModNameSortingConfig;
import mezz.jei.gui.ingredients.IListElementInfo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Comparator;
import java.util.List;
//?}

/** Experiment, applied only with {@code -Djet.integerSortKeys=true} and a JEI that looks every text up in a plain list. */
@Pseudo
@Mixin(targets = "mezz.jei.gui.ingredients.IngredientSorter", remap = false)
public abstract class IngredientSortKeysMixin {
    //? if <26.1 {
    @Redirect(method = "sortIngredients", at = @At(value = "INVOKE", target = "Ljava/util/List;sort(Ljava/util/Comparator;)V"))
    private static void jeiOptimize$sortByKeys(List<IListElementInfo<?>> elements, Comparator<IListElementInfo<?>> order,
        IClientConfig clientConfig, ModNameSortingConfig modNames, IngredientTypeSortingConfig types,
        IIngredientManager manager, List<IListElementInfo<?>> ingredients) {
        // The other stages read tags, armor and durability from the game, and may run in any order.
        List<IngredientSortStage> plain = List.of(IngredientSortStage.MOD_NAME, IngredientSortStage.INGREDIENT_TYPE,
            IngredientSortStage.CREATIVE_MENU);
        // JEI has built both orders for this list by now, so the empty sets are not looked at.
        if (!plain.equals(clientConfig.getIngredientSorterStages())
            || !SortKeys.sort(elements, IListElementInfo::getModNameForSorting, modNames.getComparatorFromMappedValues(List.of()),
                IngredientTypeSortingConfig::getIngredientTypeString, types.getComparatorFromMappedValues(List.of()),
                IListElementInfo::getCreatedIndex)) {
            elements.sort(order);
        }
    }
    //?}
}

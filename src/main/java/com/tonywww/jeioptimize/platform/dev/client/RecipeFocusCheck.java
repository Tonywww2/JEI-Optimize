package com.tonywww.jeioptimize.platform.dev.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.platform.id.GameIds;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;

import java.util.List;
//? if >=26.1 {
/*import java.util.Set;
import java.util.TreeSet;
*///?}

/** Optional checks after performance samples. Resolve the actual items and exercise JEI's public focus lookup. */
public final class RecipeFocusCheck {
    private RecipeFocusCheck() {}

    public static void run(IJeiRuntime runtime) {
        String requested = System.getProperty("jet.benchmark.focus", "");
        if (requested.isBlank()) {
            return;
        }
        var filter = runtime.getIngredientFilter();
        filter.setFilterText("");
        var stacks = filter.getFilteredIngredients(VanillaTypes.ITEM_STACK);
        var manager = runtime.getRecipeManager();
        var factory = runtime.getJeiHelpers().getFocusFactory();
        for (String item : requested.split(",")) {
            var match = stacks.stream().filter(s -> item.equals(GameIds.item(s.getItem()))).findFirst();
            if (match.isEmpty()) {
                ModInfo.LOGGER.warn("JET focus missing item={}", item);
                continue;
            }
            for (var role : RecipeIngredientRole.values()) {
                var focus = factory.createFocus(role, VanillaTypes.ITEM_STACK, match.get());
                long recipes = 0;
                long jobs = 0;
                for (var category : manager.createRecipeCategoryLookup().limitFocus(List.of(focus)).get().toList()) {
                    long count = manager.createRecipeLookup(category.getRecipeType()).limitFocus(List.of(focus)).get().count();
                    recipes += count;
                    if (category.getClass().getName().startsWith("com.minecolonies.")) {
                        jobs += count;
                    }
                }
                ModInfo.LOGGER.info("JET focus item={} role={} recipes={} minecolonies={}", item, role, recipes, jobs);
            }
        }
        //? if >=26.1 {
        /*Set<String> ids = new TreeSet<>();
        for (var category : manager.createRecipeCategoryLookup().get().toList()) {
            if ("minecraft:crafting".equals(category.getRecipeType().getUid().toString())) {
                manager.createRecipeLookup(category.getRecipeType()).get().forEach(recipe -> {
                    if (recipe instanceof net.minecraft.world.item.crafting.RecipeHolder<?> holder
                        && "sophisticatedstorage".equals(holder.id().identifier().getNamespace())) {
                        ids.add(holder.id().identifier().toString());
                    }
                });
            }
        }
        ModInfo.LOGGER.info("JET storage crafting count={} ids={}", ids.size(), ids);
        *///?}
    }
}

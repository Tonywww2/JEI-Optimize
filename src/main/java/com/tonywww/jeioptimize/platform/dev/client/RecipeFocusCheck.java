package com.tonywww.jeioptimize.platform.dev.client;

import com.tonywww.jeioptimize.platform.diagnostics.client.TraceKeys;
import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;
import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.platform.id.GameIds;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.runtime.IJeiRuntime;

import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.TreeMap;
//? if >=26.1 {
/*import java.util.Set;
import java.util.TreeSet;
*///?}

/** Optional checks after performance samples. Resolve the actual items and exercise JEI's public focus lookup. */
public final class RecipeFocusCheck {
    private RecipeFocusCheck() {}

    // Detailed evidence is opt-in and emitted only after timed queries. Keep multiplicity
    // without dumping NBT or relying on process-local object IDs for custom recipes.
    public static void traceIron(List<ItemStack> results) {
        var counts = new TreeMap<String, Integer>();
        for (ItemStack stack : results) {
            counts.merge(GameIds.item(stack.getItem()) + "/" + stack.getCount(), 1, Integer::sum);
        }
        counts.forEach((id, n) -> ModInfo.LOGGER.info("JET iron item={} n={}", id, n));
    }

    //? if forge {
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static String recipeId(mezz.jei.api.recipe.category.IRecipeCategory category, Object recipe) {
        try {
            var id = category.getRegistryName(recipe);
            if (id != null) {
                return id.toString();
            }
        } catch (RuntimeException | LinkageError ignored) {
            // Generated entries do not always have a registry key.
        }
        return "unresolved/" + recipe.getClass().getName();
    }
    //?}

    public static void run(IJeiRuntime runtime) {
        String requested = System.getProperty("jet.benchmark.focus", "");
        if (requested.isBlank() && StartupTrace.ENABLED) requested = "minecraft:iron_ingot";
        if (requested.isBlank()) {
            return;
        }
        var filter = runtime.getIngredientFilter();
        filter.setFilterText("");
        var stacks = filter.getFilteredIngredients(VanillaTypes.ITEM_STACK);
        var manager = runtime.getRecipeManager();
        var factory = runtime.getJeiHelpers().getFocusFactory();
        String pinned = System.getProperty("jet.benchmark.focusStack", "");
        for (String requestedId : requested.split(",")) {
            String item = requestedId.strip();
            boolean pin = item.equals("minecraft:iron_ingot") && !pinned.isBlank();
            var match = stacks.stream().filter(s -> item.equals(GameIds.item(s.getItem())))
                .filter(s -> !pin || pinned.equals(TraceKeys.stack(s))).findFirst();
            if (match.isEmpty()) {
                if (StartupTrace.ENABLED) StartupTrace.row("error", "missing-focus", item, pinned);
                ModInfo.LOGGER.warn("JET focus missing item={} pinned={}", item, pin);
                continue;
            }
            String fingerprint = StartupTrace.ENABLED || pin ? TraceKeys.stack(match.get()) : "";
            if (!fingerprint.isEmpty()) ModInfo.LOGGER.info("JET focus stack item={} sha256={} pinned={}", item, fingerprint, pin);
            for (var role : RecipeIngredientRole.values()) {
                try (var trace = StartupTrace.ENABLED ? StartupTrace.focus(item, role.name(), fingerprint) : null) {
                    var focus = factory.createFocus(role, VanillaTypes.ITEM_STACK, match.get());
                    long recipes = 0;
                    long jobs = 0;
                    for (var category : manager.createRecipeCategoryLookup().limitFocus(List.of(focus)).get().toList()) {
                        var type = category.getRecipeType();
                        var stream = manager.createRecipeLookup(type).limitFocus(List.of(focus)).get();
                        long count;
                        var snapshot = StartupTrace.ENABLED ? stream.toList() : null;
                        if (snapshot != null) {
                            StartupTrace.lookup("result", type.getUid().toString(), null, snapshot);
                        }
                        //? if forge {
                        if (role == RecipeIngredientRole.OUTPUT && item.equals("minecraft:iron_ingot")
                            && Boolean.getBoolean("jet.benchmark.traceIron")) {
                            var counts = new TreeMap<String, Integer>();
                            var entries = snapshot == null ? stream.toList() : snapshot;
                            for (var entry : entries) {
                                counts.merge(recipeId(category, entry), 1, Integer::sum);
                            }
                            counts.forEach((id, n) -> ModInfo.LOGGER.info("JET iron output={} id={} n={}",
                                type.getUid(), id, n));
                            count = entries.size();
                        } else {
                            count = snapshot == null ? stream.count() : snapshot.size();
                        }
                        //?} else {
                        /*count = snapshot == null ? stream.count() : snapshot.size();
                        *///?}
                        recipes += count;
                        if (category.getClass().getName().startsWith("com.minecolonies.")) {
                            jobs += count;
                        }
                    }
                    if (StartupTrace.ENABLED) StartupTrace.row("focus-total", item, role.name(), recipes, jobs);
                    ModInfo.LOGGER.info("JET focus item={} role={} recipes={} minecolonies={}", item, role, recipes, jobs);
                }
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

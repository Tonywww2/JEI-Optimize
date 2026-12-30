package com.tonywww.jeioptimize.compat.mekanism;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.platform.compat.mekanism.MekanismIngredients.OutputKey;
import com.tonywww.jeioptimize.platform.compat.mekanism.MekanismIngredients;
import com.tonywww.jeioptimize.platform.recipe.CachedRecipeGetter;
import com.tonywww.jeioptimize.platform.recipe.JeiIngredientUid;
import com.tonywww.jeioptimize.platform.recipe.RecipeIngredientAccess;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.runtime.IIngredientManager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MekanismNutritionalRecipeCompactor {
    private static final String RECIPE_CLASS = "mekanism.common.recipe.impl.NutritionalLiquifierIRecipe";
    private static final String CREATOR_ACCESS_CLASS = "mekanism.api.recipes.ingredients.creator.IngredientCreatorAccess";
    private static final AtomicBoolean WARNING_LOGGED = new AtomicBoolean();
    private static final CachedRecipeGetter REPRESENTATIONS = new CachedRecipeGetter("getRepresentations");
    private static final CachedRecipeGetter FLUID = new CachedRecipeGetter("fluid");
    private static final CachedRecipeGetter CONTAINER = new CachedRecipeGetter("optionalItem");

    private MekanismNutritionalRecipeCompactor() {
    }

    public static List<?> compact(List<?> recipes, IIngredientManager ingredientManager) {
        if (!JeiOptFeatureFlags.compactMekanismNutritionalLiquifier()
            || recipes == null
            || recipes.size() < 2) {
            return recipes;
        }

        Object first = recipes.get(0);
        if (first == null || !RECIPE_CLASS.equals(first.getClass().getName())) {
            return recipes;
        }

        try {
            Class<?> recipeClass = first.getClass();
            Method inputMethod = recipeClass.getMethod("getInput");
            Method outputsMethod = recipeClass.getMethod("getOutputDefinition");
            IIngredientHelper<ItemStack> helper = ingredientManager.getIngredientHelper(VanillaTypes.ITEM_STACK);
            Map<OutputKey, Group> groups = new LinkedHashMap<>();

            for (Object recipe : recipes) {
                if (recipe == null || recipe.getClass() != recipeClass) {
                    return recipes;
                }
                Object input = inputMethod.invoke(recipe);
                Object outputValue = outputsMethod.invoke(recipe);
                if (!(outputValue instanceof List<?> outputs) || outputs.size() != 1) {
                    return recipes;
                }
                Object output = outputs.get(0);
                if (!MekanismIngredients.nonEmptyFluid(output)) {
                    return recipes;
                }
                Group group = groups.computeIfAbsent(MekanismIngredients.outputKey(output), ignored -> new Group(output));
                if (!addUnitInputs(input, helper, group.inputs())) {
                    return recipes;
                }
            }

            if (groups.size() == recipes.size()) {
                return recipes;
            }
            Object creator = Class.forName(CREATOR_ACCESS_CLASS, false, recipeClass.getClassLoader())
                .getMethod("item")
                .invoke(null);
            Method fromIngredient = findFromIngredient(creator.getClass());
            Constructor<?> constructor = findConstructor(recipeClass);
            List<Object> compacted = new ArrayList<>(groups.size());
            for (Group group : groups.values()) {
                if (group.inputs().isEmpty()) {
                    return recipes;
                }
                Ingredient merged = RecipeIngredientAccess.ofStacks(group.inputs().values().stream());
                Object mekanismIngredient = fromIngredient.getParameterCount() == 1
                    ? fromIngredient.invoke(creator, merged)
                    : fromIngredient.invoke(creator, merged, 1);
                Item item = group.inputs().values().iterator().next().getItem();
                compacted.add(constructor.newInstance(item, mekanismIngredient, group.output()));
            }

            ModInfo.LOGGER.debug(
                "JEI Optimize compacted Mekanism Nutritional Liquifier recipes from {} to {} pages",
                recipes.size(),
                compacted.size()
            );
            return List.copyOf(compacted);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            if (WARNING_LOGGED.compareAndSet(false, true)) {
                ModInfo.LOGGER.warn(
                    "Could not compact Mekanism Nutritional Liquifier recipes; keeping the original recipes",
                    error
                );
            }
            return recipes;
        }
    }

    /**
     * Compacts the per-food recipes that NeoForge 1.21.1 releases build as a map keyed by synthetic recipe
     * IDs. Foods with the same fluid output and the same leftover container share one recipe listing every
     * food as its input, keyed by the first food's ID.
     */
    public static Map<?, ?> compactLiquification(Map<?, ?> recipes, IIngredientManager ingredientManager) {
        if (!JeiOptFeatureFlags.compactMekanismNutritionalLiquifier()
            || recipes == null
            || recipes.size() < 2) {
            return recipes;
        }

        try {
            Class<?> recipeClass = null;
            Method inputMethod = null;
            Method outputMethod = null;
            IIngredientHelper<ItemStack> helper = ingredientManager.getIngredientHelper(VanillaTypes.ITEM_STACK);
            Map<LiquificationKey, LiquificationGroup> groups = new LinkedHashMap<>();

            for (Map.Entry<?, ?> entry : recipes.entrySet()) {
                Object recipe = entry.getValue();
                if (recipe == null || !RECIPE_CLASS.equals(recipe.getClass().getName())) {
                    return recipes;
                }
                if (recipeClass == null) {
                    recipeClass = recipe.getClass();
                    inputMethod = recipeClass.getMethod("getInput");
                    outputMethod = recipeClass.getMethod("getOutputRaw");
                } else if (recipe.getClass() != recipeClass) {
                    return recipes;
                }
                Object input = inputMethod.invoke(recipe);
                Object output = outputMethod.invoke(recipe);
                if (input == null || output == null) {
                    return recipes;
                }
                Object fluid = FLUID.read(output);
                if (!MekanismIngredients.nonEmptyFluid(fluid)
                    || !(CONTAINER.read(output) instanceof ItemStack container)) {
                    return recipes;
                }
                LiquificationKey key = new LiquificationKey(
                    MekanismIngredients.outputKey(fluid),
                    container.getItem(),
                    RecipeIngredientAccess.stackData(container),
                    container.getCount()
                );
                LiquificationGroup group = groups.computeIfAbsent(
                    key,
                    ignored -> new LiquificationGroup(entry.getKey(), fluid, container)
                );
                if (!addUnitInputs(input, helper, group.inputs())) {
                    return recipes;
                }
            }
            if (groups.size() == recipes.size()) {
                return recipes;
            }

            Object creator = Class.forName(CREATOR_ACCESS_CLASS, false, recipeClass.getClassLoader())
                .getMethod("item")
                .invoke(null);
            Method fromIngredient = findFromIngredient(creator.getClass());
            Constructor<?> constructor = findLiquificationConstructor(recipeClass);
            Map<Object, Object> compacted = new LinkedHashMap<>();
            for (LiquificationGroup group : groups.values()) {
                if (group.inputs().isEmpty()) {
                    return recipes;
                }
                Ingredient merged = RecipeIngredientAccess.ofStacks(group.inputs().values().stream());
                Object mekanismIngredient = fromIngredient.getParameterCount() == 1
                    ? fromIngredient.invoke(creator, merged)
                    : fromIngredient.invoke(creator, merged, 1);
                compacted.put(group.firstKey(), constructor.newInstance(mekanismIngredient, group.fluid(), group.container()));
            }

            ModInfo.LOGGER.debug(
                "JEI Optimize compacted Mekanism Nutritional Liquifier recipes from {} to {} pages",
                recipes.size(),
                compacted.size()
            );
            return compacted;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            if (WARNING_LOGGED.compareAndSet(false, true)) {
                ModInfo.LOGGER.warn(
                    "Could not compact Mekanism Nutritional Liquifier recipes; keeping the original recipes",
                    error
                );
            }
            return recipes;
        }
    }

    // Rebuilding an ingredient from item alternatives with count one is only lossless for
    // plain unit ingredients. Keep the entire original batch if any input is ambiguous.
    private static boolean addUnitInputs(Object input, IIngredientHelper<ItemStack> helper,
        Map<Object, ItemStack> items) throws ReflectiveOperationException {
        if (input == null || !MekanismIngredients.isPlainUnit(input)) {
            return false;
        }
        if (!(REPRESENTATIONS.read(input) instanceof List<?> representations) || representations.isEmpty()) {
            return false;
        }
        for (Object representation : representations) {
            if (!(representation instanceof ItemStack stack) || stack.isEmpty() || stack.getCount() != 1) {
                return false;
            }
            if (MekanismIngredients.hasMetadata(stack)) {
                return false;
            }
            Object key = JeiIngredientUid.recipe(helper, stack);
            if (key == null) {
                return false;
            }
            ItemStack previous = items.putIfAbsent(key, stack);
            if (previous != null && previous.getItem() != stack.getItem()) {
                return false;
            }
        }
        return true;
    }

    private static Constructor<?> findLiquificationConstructor(Class<?> recipeClass) throws NoSuchMethodException {
        for (Constructor<?> constructor : recipeClass.getConstructors()) {
            Class<?>[] parameters = constructor.getParameterTypes();
            if (parameters.length == 3 && !Item.class.isAssignableFrom(parameters[0])
                && ItemStack.class.equals(parameters[2])) {
                return constructor;
            }
        }
        throw new NoSuchMethodException(recipeClass.getName() + " (ingredient, fluid, container) constructor");
    }

    private static Method findFromIngredient(Class<?> creatorClass) throws NoSuchMethodException {
        Method fallback = null;
        for (Method method : creatorClass.getMethods()) {
            if (!"from".equals(method.getName()) || method.getParameterCount() < 1) {
                continue;
            }
            Class<?>[] parameters = method.getParameterTypes();
            if (Ingredient.class.equals(parameters[0])) {
                if (parameters.length == 1) {
                    return method;
                }
                if (parameters.length == 2 && parameters[1] == int.class) {
                    fallback = method;
                }
            }
        }
        if (fallback != null) {
            return fallback;
        }
        throw new NoSuchMethodException(creatorClass.getName() + ".from(Ingredient[, int])");
    }

    private static Constructor<?> findConstructor(Class<?> recipeClass) throws NoSuchMethodException {
        for (Constructor<?> constructor : recipeClass.getConstructors()) {
            Class<?>[] parameters = constructor.getParameterTypes();
            if (parameters.length == 3 && Item.class.isAssignableFrom(parameters[0])) {
                return constructor;
            }
        }
        throw new NoSuchMethodException(recipeClass.getName() + " Item constructor");
    }

    private record LiquificationKey(OutputKey fluid, Item container, Object containerMetadata, int containerCount) {
    }

    private record LiquificationGroup(Object firstKey, Object fluid, ItemStack container, Map<Object, ItemStack> inputs) {
        private LiquificationGroup(Object firstKey, Object fluid, ItemStack container) {
            this(firstKey, fluid, container, new LinkedHashMap<>());
        }
    }

    private record Group(Object output, Map<Object, ItemStack> inputs) {
        private Group(Object output) {
            this(output, new LinkedHashMap<>());
        }
    }
}
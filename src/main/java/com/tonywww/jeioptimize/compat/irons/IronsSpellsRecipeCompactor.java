package com.tonywww.jeioptimize.compat.irons;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.recipe.CoveragePairPlanner;
import com.tonywww.jeioptimize.platform.recipe.CachedRecipeGetter;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

public final class IronsSpellsRecipeCompactor {
    private static final String RECIPE_CLASS = "io.redspace.ironsspellbooks.jei.ArcaneAnvilJeiRecipe";
    private static final String SPELL_REGISTRY_CLASS = "io.redspace.ironsspellbooks.api.registry.SpellRegistry";
    private static final String SPELL_CONTAINER_CLASS = "io.redspace.ironsspellbooks.api.spells.ISpellContainer";
    private static final String ITEM_REGISTRY_CLASS = "io.redspace.ironsspellbooks.registries.ItemRegistry";

    private static final Map<Object, RecipePlan> PLANS = Collections.synchronizedMap(new WeakHashMap<>());
    private static final AtomicBoolean WARNING_LOGGED = new AtomicBoolean();
    private static final CachedRecipeGetter SPELL_ID = new CachedRecipeGetter("getSpellId");
    private static final CachedRecipeGetter MIN_LEVEL = new CachedRecipeGetter("getMinLevel");
    private static final CachedRecipeGetter MAX_LEVEL = new CachedRecipeGetter("getMaxLevel");

    private IronsSpellsRecipeCompactor() {
    }

    public static void clear() {
        PLANS.clear();
        WARNING_LOGGED.set(false);
    }

    public static List<?> compact(List<?> recipes) {
        if (recipes == null || recipes.isEmpty()) {
            return recipes;
        }

        try {
            ClassLoader classLoader = recipes.get(0).getClass().getClassLoader();
            Class<?> recipeClass = Class.forName(RECIPE_CLASS, false, classLoader);
            Field leftItemField = declaredField(recipeClass, "leftItem");
            Field rightItemField = declaredField(recipeClass, "rightItem");

            List<Object> imbueRecipes = new ArrayList<>();
            for (Object recipe : recipes) {
                if (recipeClass.isInstance(recipe)
                    && leftItemField.get(recipe) instanceof Item
                    && rightItemField.get(recipe) == null) {
                    imbueRecipes.add(recipe);
                }
            }
            if (imbueRecipes.isEmpty()) {
                return recipes;
            }

            List<SpellVariant> variants = spellVariants(classLoader);
            List<CoveragePairPlanner.Pair> plan = CoveragePairPlanner.plan(imbueRecipes.size(), variants.size());
            if (plan.isEmpty()) {
                return recipes;
            }

            List<List<SpellVariant>> variantsByRecipe = new ArrayList<>(imbueRecipes.size());
            for (int index = 0; index < imbueRecipes.size(); index++) {
                variantsByRecipe.add(new ArrayList<>());
            }
            for (CoveragePairPlanner.Pair pair : plan) {
                variantsByRecipe.get(pair.itemIndex()).add(variants.get(pair.variantIndex()));
            }
            Class<?> tupleType = Class.forName(RECIPE_CLASS + "$Tuple", false, classLoader);
            RecipeFactory factory = new RecipeFactory(findScrollItem(classLoader),
                findScrollFactory(classLoader, variants.get(0).spell()), findConstructor(tupleType, 3));
            for (int index = 0; index < imbueRecipes.size(); index++) {
                Object recipe = imbueRecipes.get(index);
                Object item = leftItemField.get(recipe);
                PLANS.put(recipe, new RecipePlan(item, List.copyOf(variantsByRecipe.get(index)), factory));
            }

            ModInfo.LOGGER.debug(
                "JEI Optimize compacted Iron's Spells imbuing from {} combinations to {} representative combinations across {} recipes",
                (long) imbueRecipes.size() * variants.size(),
                plan.size(),
                imbueRecipes.size()
            );
            return recipes;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            warnOnce("Could not compact Iron's Spells Arcane Anvil recipes; keeping its original recipes", error);
            return recipes;
        }
    }

    public static Object createRecipeItems(Object recipe) {
        RecipePlan plan = PLANS.get(recipe);
        if (plan == null || !(plan.item() instanceof Item item) || plan.variants().isEmpty()) {
            return null;
        }

        try {
            RecipeFactory factory = plan.factory();
            ItemStack leftStack = new ItemStack(item);
            List<ItemStack> scrollStacks = new ArrayList<>(plan.variants().size());
            List<ItemStack> resultStacks = new ArrayList<>(plan.variants().size());
            for (SpellVariant variant : plan.variants()) {
                ItemStack scrollStack = new ItemStack(factory.scrollItem());
                ItemStack resultStack = new ItemStack(item);
                factory.createScroll().invoke(null, variant.spell(), variant.level(), scrollStack);
                factory.createScroll().invoke(null, variant.spell(), variant.level(), resultStack);
                scrollStacks.add(scrollStack);
                resultStacks.add(resultStack);
            }

            return factory.tuple().newInstance(
                List.of(leftStack),
                List.copyOf(scrollStacks),
                List.copyOf(resultStacks)
            );
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            warnOnce("Could not materialize compact Iron's Spells recipe; using its original recipe", error);
            return null;
        }
    }

    private static List<SpellVariant> spellVariants(ClassLoader classLoader) throws ReflectiveOperationException {
        Class<?> registryClass = Class.forName(SPELL_REGISTRY_CLASS, false, classLoader);
        Object enabledSpellsValue = registryClass.getMethod("getEnabledSpells").invoke(null);
        if (!(enabledSpellsValue instanceof List<?> enabledSpells)) {
            return List.of();
        }

        record NamedSpell(Object spell, String id) {}
        List<NamedSpell> sortedSpells = new ArrayList<>(enabledSpells.size());
        for (Object spell : enabledSpells) {
            sortedSpells.add(new NamedSpell(spell, spellId(spell)));
        }
        sortedSpells.sort(Comparator.comparing(NamedSpell::id));

        List<SpellVariant> variants = new ArrayList<>();
        for (NamedSpell entry : sortedSpells) {
            Object spell = entry.spell();
            int minimum = (int) MIN_LEVEL.read(spell);
            int maximum = (int) MAX_LEVEL.read(spell);
            for (int level = minimum; level <= maximum; level++) {
                variants.add(new SpellVariant(spell, level));
            }
        }
        return List.copyOf(variants);
    }

    private static String spellId(Object spell) {
        try {
            Object id = SPELL_ID.read(spell);
            return id == null ? spell.getClass().getName() : id.toString();
        } catch (ReflectiveOperationException | RuntimeException error) {
            return spell.getClass().getName();
        }
    }

    private static Item findScrollItem(ClassLoader classLoader) throws ReflectiveOperationException {
        Class<?> itemRegistryClass = Class.forName(ITEM_REGISTRY_CLASS, false, classLoader);
        Object holder = itemRegistryClass.getField("SCROLL").get(null);
        Object value = holder instanceof Supplier<?> supplier
            ? supplier.get()
            : holder.getClass().getMethod("get").invoke(holder);
        if (value instanceof Item item) {
            return item;
        }
        throw new ReflectiveOperationException("Iron's Spells scroll registry entry is not an Item");
    }

    private static Method findScrollFactory(ClassLoader classLoader, Object spell) throws ReflectiveOperationException {
        Class<?> containerClass = Class.forName(SPELL_CONTAINER_CLASS, false, classLoader);
        for (Method method : containerClass.getMethods()) {
            if (method.getName().equals("createScrollContainer") && Modifier.isStatic(method.getModifiers())
                && method.getParameterCount() == 3) {
                Class<?>[] parameters = method.getParameterTypes();
                if (parameters[0].isInstance(spell) && parameters[1] == int.class && parameters[2] == ItemStack.class) {
                    return method;
                }
            }
        }
        throw new NoSuchMethodException(SPELL_CONTAINER_CLASS + ".createScrollContainer");
    }

    private static Field declaredField(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static Constructor<?> findConstructor(Class<?> type, int parameterCount)
        throws NoSuchMethodException {
        for (Constructor<?> constructor : type.getDeclaredConstructors()) {
            if (constructor.getParameterCount() == parameterCount) {
                constructor.setAccessible(true);
                return constructor;
            }
        }
        throw new NoSuchMethodException(type.getName() + " constructor with " + parameterCount + " parameters");
    }

    private static void warnOnce(String message, Throwable error) {
        if (WARNING_LOGGED.compareAndSet(false, true)) {
            ModInfo.LOGGER.warn(message, error);
        }
    }

    private record RecipeFactory(Item scrollItem, Method createScroll, Constructor<?> tuple) {
    }

    private record RecipePlan(Object item, List<SpellVariant> variants, RecipeFactory factory) {
    }

    private record SpellVariant(Object spell, int level) {
    }
}
package com.tonywww.jeioptimize.core.recipe;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.platform.recipe.JeiIngredientUid;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.runtime.IIngredientManager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.IdentityHashMap;

public final class JeiRecipeGenerationLimiter {
    private static final ThreadLocal<Deque<Context>> ANVIL = ThreadLocal.withInitial(ArrayDeque::new);
    private static final ThreadLocal<Deque<Context>> GRINDSTONE = ThreadLocal.withInitial(ArrayDeque::new);

    private JeiRecipeGenerationLimiter() {
    }

    public static void beginAnvil(IIngredientManager ingredientManager, int limitPerEnchantment) {
        ANVIL.remove();
        begin(ANVIL, ingredientManager, limitPerEnchantment);
    }

    public static boolean shouldKeepAnvil(Object enchantmentGroup, ItemStack stack) {
        return shouldKeep(ANVIL, enchantmentGroup, stack);
    }

    public static void endAnvil() {
        end(ANVIL, "anvil");
    }

    public static void clearAnvil() {
        ANVIL.remove();
    }

    public static void beginGrindstone(IIngredientManager ingredientManager, int limitPerEnchantment) {
        GRINDSTONE.remove();
        begin(GRINDSTONE, ingredientManager, limitPerEnchantment);
    }

    public static boolean shouldKeepGrindstone(Object enchantmentGroup, ItemStack stack) {
        return shouldKeep(GRINDSTONE, enchantmentGroup, stack);
    }

    public static void endGrindstone() {
        end(GRINDSTONE, "grindstone");
    }

    public static void clearGrindstone() {
        GRINDSTONE.remove();
    }

    public static void clearAll() {
        ANVIL.remove();
        GRINDSTONE.remove();
    }

    static boolean hasAnvilContext() {
        return hasContext(ANVIL);
    }

    static boolean hasGrindstoneContext() {
        return hasContext(GRINDSTONE);
    }

    private static void begin(
        ThreadLocal<Deque<Context>> contextHolder,
        IIngredientManager ingredientManager,
        int limitPerEnchantment
    ) {
        try {
            IIngredientHelper<ItemStack> ingredientHelper = ingredientManager.getIngredientHelper(VanillaTypes.ITEM_STACK);
            contextHolder.get().push(new Context(ingredientHelper, new RepresentativeItemLimiter(limitPerEnchantment), new IdentityHashMap<>()));
        } catch (RuntimeException ignored) {
        }
    }

    private static boolean shouldKeep(
        ThreadLocal<Deque<Context>> contextHolder,
        Object enchantmentGroup,
        ItemStack stack
    ) {
        Context context = contextHolder.get().peek();
        if (context == null || enchantmentGroup == null || stack == null) {
            return true;
        }

        Object itemKey;
        try {
            itemKey = JeiIngredientUid.grouping(context.ingredientHelper(), stack);
        } catch (RuntimeException ignored) {
            itemKey = ItemStackRepresentativeSelector.itemKey(stack);
        }
        String family = JeiIngredientUid.stringFamily(itemKey);
        if (family == null) {
            // Cache registry names only for an actual Item UID. Never cache a helper decision,
            // a stack or custom grouping data. Each recipe generation owns its own cache.
            Item item = stack.getItem();
            family = itemKey == item ? context.itemNames().get(item) : null;
            if (family == null) {
                family = ItemStackRepresentativeSelector.itemKey(stack);
                if (itemKey == item && context.itemNames().size() < 4096) {
                    context.itemNames().put(item, family);
                }
            }
        }
        return context.limiter().shouldKeep(enchantmentGroup, itemKey, family);
    }

    private static boolean hasContext(ThreadLocal<Deque<Context>> contextHolder) {
        Deque<Context> contexts = contextHolder.get();
        boolean present = !contexts.isEmpty();
        if (!present) {
            contextHolder.remove();
        }
        return present;
    }

    private static void end(ThreadLocal<Deque<Context>> contextHolder, String category) {
        Deque<Context> contexts = contextHolder.get();
        Context context = contexts.poll();
        if (contexts.isEmpty()) {
            contextHolder.remove();
        }
        if (context != null) {
            RepresentativeItemLimiter limiter = context.limiter();
            ModInfo.LOGGER.debug(
                "JEI Optimize {} representative selection kept {} of {} compatible items across {} enchantments",
                category,
                limiter.selectedCount(),
                limiter.consideredCount(),
                limiter.groupCount()
            );
        }
    }

    private record Context(
        IIngredientHelper<ItemStack> ingredientHelper,
        RepresentativeItemLimiter limiter,
        IdentityHashMap<Item, String> itemNames
    ) {
    }
}
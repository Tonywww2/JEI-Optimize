package com.tonywww.jeioptimize.platform.recipe;

//? if forge {
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.CapabilityProvider;

import java.lang.reflect.Field;
import java.util.Iterator;
import java.util.List;
import java.util.stream.Stream;
//?}

/** Eligibility after one real construction and one real negative result. Never force capability initialization. */
public final class GrindstoneDefaults {
    private GrindstoneDefaults() {}

    //? if forge {
    private static final Class<?> REGISTRY_LIST = Stream.empty().toList().getClass();
    private static final Class<?> REGISTRY_ITERATOR = Stream.empty().toList().iterator().getClass();
    private static final Field LAZY = field(CapabilityProvider.class, "isLazy");
    private static final Field INITIALIZED = field(CapabilityProvider.class, "initialized");
    private static final Field TAG = field(ItemStack.class, "tag", "f_41590_");

    public static boolean canObserve(List<Item> items, Iterator<Item> iterator) {
        return items.getClass() == REGISTRY_LIST && iterator.getClass() == REGISTRY_ITERATOR
            && LAZY != null && INITIALIZED != null && TAG != null;
    }

    public static boolean isStableRejection(Item item, ItemStack stack) {
        if (item == null || stack == null || (item.getClass() != Item.class && item.getClass() != BlockItem.class)) {
            return false;
        }
        try {
            // The class probe verifies the getters, damage test and all code before the short circuit.
            // Check actual state as well: an eagerly gathered provider can fire attachment events.
            return LAZY.getBoolean(stack) && !INITIALIZED.getBoolean(stack) && TAG.get(stack) == null
                && item == stack.getItem() && !item.canBeDepleted();
        } catch (IllegalAccessException | RuntimeException ignored) {
            return false;
        }
    }

    private static Field field(Class<?> owner, String... names) {
        for (String name : names) {
            try {
                Field field = owner.getDeclaredField(name);
                return field.trySetAccessible() ? field : null;
            } catch (NoSuchFieldException ignored) {
                // Try the production name on a remapped client.
            } catch (RuntimeException ignored) {
                return null;
            }
        }
        return null;
    }
    //?}
}

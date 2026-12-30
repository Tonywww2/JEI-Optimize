package com.tonywww.jeioptimize.platform.compat.minecolonies;

import net.minecraft.world.item.ItemStack;
//? if forge {
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.capabilities.CapabilityDispatcher;
import net.minecraftforge.common.extensions.IForgeItem;
//?}

/** Only plain items with Forge's default (always false) action handler qualify. */
public final class PlainToolCandidate {
    //? if forge {
    private static final ClassValue<Boolean> DEFAULT_ACTION = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("canPerformAction", ItemStack.class, ToolAction.class)
                    .getDeclaringClass() == IForgeItem.class;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unknown) {
                return false;
            }
        }
    };
    //?}

    private PlainToolCandidate() {}

    public static boolean eligible(ItemStack stack) {
        //? if forge {
        return unchanged(stack) && DEFAULT_ACTION.get(stack.getItem().getClass());
        //?} else {
        /*return false;
        *///?}
    }

    public static boolean unchanged(ItemStack stack) {
        //? if forge {
        try {
            // A null dispatcher is compatible only when no capability writes state.
            return stack.getCount() == 1 && stack.getTag() == null
                && stack.areCapsCompatible((CapabilityDispatcher) null);
        } catch (RuntimeException | LinkageError unknown) {
            return false;
        }
        //?} else {
        /*return false;
        *///?}
    }
}

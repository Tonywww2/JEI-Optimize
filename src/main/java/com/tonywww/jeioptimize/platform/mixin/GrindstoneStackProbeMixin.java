package com.tonywww.jeioptimize.platform.mixin;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

/** Read the transformed methods in postApply without touching any item, stack or constructor. */
@Mixin(value = {Item.class, ItemStack.class, BlockItem.class}, priority = 1, remap = false)
public abstract class GrindstoneStackProbeMixin {
}

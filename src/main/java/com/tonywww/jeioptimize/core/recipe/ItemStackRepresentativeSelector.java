package com.tonywww.jeioptimize.core.recipe;

import com.tonywww.jeioptimize.platform.id.GameIds;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public final class ItemStackRepresentativeSelector {
    private ItemStackRepresentativeSelector() {
    }

    public static List<ItemStack> selectFamilies(List<ItemStack> stacks, int limit) {
        return ParallelRepresentativeSelector.selectFamilies(stacks, ItemStackRepresentativeSelector::itemKey, limit, true);
    }

    public static ParallelSelection selectParallelFamilies(
        List<ItemStack> inputs,
        List<ItemStack> outputs,
        int limit
    ) {
        ParallelRepresentativeSelector.Selection<ItemStack, ItemStack> selection =
            ParallelRepresentativeSelector.selectParallelFamilies(
                inputs,
                outputs,
                ItemStackRepresentativeSelector::itemKey,
                limit,
                true
            );
        return new ParallelSelection(selection.inputs(), selection.outputs());
    }

    public static ParallelSelection selectParallelExamples(
        List<ItemStack> inputs,
        List<ItemStack> outputs,
        int limit
    ) {
        ParallelRepresentativeSelector.Selection<ItemStack, ItemStack> selection =
            ParallelRepresentativeSelector.selectParallelExamples(inputs, outputs, limit);
        return new ParallelSelection(selection.inputs(), selection.outputs());
    }

    public static String itemKey(ItemStack stack) {
        return GameIds.item(stack.getItem());
    }

    public record ParallelSelection(List<ItemStack> inputs, List<ItemStack> outputs) {
    }
}
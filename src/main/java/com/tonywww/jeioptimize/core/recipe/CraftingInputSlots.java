package com.tonywww.jeioptimize.core.recipe;

import java.util.AbstractList;
import java.util.function.IntFunction;

/**
 * JEI's private three-by-three input grid. Its two void consumers access cells in increasing
 * row-major order. Unused slots contribute nothing to a flattened role and cannot escape.
 */
public final class CraftingInputSlots<S> extends AbstractList<S> {
    private final IntFunction<S> create;
    private final Object[] slots = new Object[9];

    public CraftingInputSlots(IntFunction<S> create) {
        this.create = create;
        // Even a recipe without inputs must produce the original empty INPUT key.
        slots[0] = create.apply(0);
    }

    @Override
    public int size() {
        return slots.length;
    }

    @Override
    @SuppressWarnings("unchecked")
    public S get(int index) {
        S slot = (S) slots[index];
        if (slot == null) {
            slots[index] = slot = create.apply(index);
        }
        return slot;
    }
}

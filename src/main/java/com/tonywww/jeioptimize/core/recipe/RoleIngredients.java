package com.tonywww.jeioptimize.core.recipe;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/** Ordered shallow snapshot of one role. A slot's null placeholders only matter to focus links. */
public final class RoleIngredients {
    private RoleIngredients() {}

    public static <S, V> List<V> collect(List<S> slots, Function<S, ? extends List<? extends V>> ingredients) {
        V first = null;
        ArrayList<V> result = null;
        for (int i = 0, n = slots.size(); i < n; i++) {
            List<? extends V> values = ingredients.apply(slots.get(i));
            for (int j = 0, size = values.size(); j < size; j++) {
                V value = values.get(j);
                if (value == null) {
                    continue;
                }
                if (first == null) {
                    first = value;
                } else {
                    if (result == null) {
                        result = new ArrayList<>(Math.max(2, Math.min(size, 64)));
                        result.add(first);
                    }
                    result.add(value);
                }
            }
        }
        if (result != null) {
            return Collections.unmodifiableList(result);
        }
        // Stream.toList accepts null queries even though this role has no null elements.
        return first == null ? Collections.emptyList() : Collections.singletonList(first);
    }
}

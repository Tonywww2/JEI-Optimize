package com.tonywww.jeioptimize.content.ingredients;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

public final class ContentListFilter {
    private ContentListFilter() {
    }

    /** Keep JEI's original list until a configured rule removes the first entry. */
    public static <T> List<T> withoutMatches(List<T> input, Predicate<T> remove) {
        List<T> kept = null;
        int index = 0;
        for (T value : input) {
            if (remove.test(value)) {
                if (kept == null) {
                    kept = new ArrayList<>(input.size() - 1);
                    kept.addAll(input.subList(0, index));
                }
            } else if (kept != null) {
                kept.add(value);
            }
            index++;
        }
        return kept == null ? input : kept;
    }
}

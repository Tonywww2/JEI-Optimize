package com.tonywww.jeioptimize.platform.index.client;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/**
 * Lets a search storage hold each distinct text once. The storage gets one element list per text instead of an
 * element, so its search results are lists that have to be expanded.
 */
public final class SharedTexts<T> {
    /** Must keep identity equality. JEI's suffix tree skips a value that equals a stored one. */
    static final class Elements<T> {
        private List<T> values;

        private Elements(T first) {
            values = List.of(first);
        }

        private void add(T value) {
            if (values.size() == 1) {
                values = new ArrayList<>(values);
            }
            values.add(value);
        }
    }

    private final Map<String, Elements<T>> texts = new HashMap<>();
    private int links;

    /** Storages known to keep elements without looking at them: JEI's own and those of Just Enough Characters. */
    public static boolean supports(Object storage) {
        return switch (storage.getClass().getName()) {
            case "mezz.jei.core.search.suffixtree.GeneralizedSuffixTree",
                "me.towdium.jecharacters.utils.FakeTree",
                "me.towdium.jecharacters.JechSearchStorage" -> true;
            default -> false;
        };
    }

    void put(String text, T value, BiConsumer<String, Elements<T>> storage) {
        links++;
        Elements<T> known = texts.get(text);
        if (known != null) {
            known.add(value);
            return;
        }
        Elements<T> added = new Elements<>(value);
        storage.accept(text, added);
        texts.put(text, added);
    }

    static <T> Consumer<Collection<Elements<T>>> expand(Consumer<Collection<T>> receiver) {
        return found -> found.forEach(elements -> receiver.accept(elements.values));
    }

    void all(Consumer<Collection<T>> receiver) {
        texts.values().forEach(elements -> receiver.accept(elements.values));
    }

    String statistics(String storage) {
        return "SharedTextStorage: " + texts.size() + "/" + links + " texts, " + storage;
    }
}

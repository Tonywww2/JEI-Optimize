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

        private Elements() {
            values = List.of();
        }

        Elements(T first) {
            values = List.of(first);
        }

        private void add(T value) {
            if (values.isEmpty()) {
                values = List.of(value);
                return;
            }
            if (values.size() == 1) {
                values = new ArrayList<>(values);
            }
            values.add(value);
        }

        private void send(Consumer<Collection<T>> receiver) {
            if (!values.isEmpty()) {
                receiver.accept(values);
            }
        }
    }

    private final Map<String, Elements<T>> texts = new HashMap<>();
    private int links;
    private int reserved;
    private int bound;

    /** Storages known to keep elements without looking at them: JEI's own and those of Just Enough Characters. */
    public static boolean supports(Object storage) {
        return switch (storage.getClass().getName()) {
            case "mezz.jei.core.search.suffixtree.GeneralizedSuffixTree",
                "me.towdium.jecharacters.utils.FakeTree",
                "me.towdium.jecharacters.JechSearchStorage" -> true;
            default -> false;
        };
    }

    /** An empty posting is never observable, including through an all-elements query. */
    void reserve(String text, BiConsumer<String, Elements<T>> storage) {
        if (!text.isEmpty() && !texts.containsKey(text)) {
            Elements<T> added = new Elements<>();
            storage.accept(text, added);
            texts.put(text, added);
            reserved++;
        }
    }

    int bound() {
        return bound;
    }

    boolean hasReservations() {
        return reserved != 0;
    }

    boolean bind(String text, T value) {
        Elements<T> known = texts.get(text);
        if (known == null) {
            return false;
        }
        if (known.values.isEmpty()) {
            bound++;
        }
        known.add(value);
        links++;
        return true;
    }

    void put(String text, T value, BiConsumer<String, Elements<T>> storage) {
        if (bind(text, value)) {
            return;
        }
        links++;
        Elements<T> added = new Elements<>(value);
        storage.accept(text, added);
        texts.put(text, added);
    }

    static <T> Consumer<Collection<Elements<T>>> expand(Consumer<Collection<T>> receiver) {
        return found -> found.forEach(elements -> elements.send(receiver));
    }

    void all(Consumer<Collection<T>> receiver) {
        texts.values().forEach(elements -> elements.send(receiver));
    }

    String statistics(String storage) {
        return "SharedTextStorage: " + (texts.size() - reserved + bound) + "/" + links + " texts, " + storage;
    }
}

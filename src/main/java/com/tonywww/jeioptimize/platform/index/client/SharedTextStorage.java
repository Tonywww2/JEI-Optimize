package com.tonywww.jeioptimize.platform.index.client;

//? if <26.1 {
import mezz.jei.core.search.ISearchStorage;
import mezz.jei.core.search.suffixtree.GeneralizedSuffixTree;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
//?}

/**
 * JEI's own suffix tree with each distinct text stored once. Elements can be added at any time, as in JEI.
 * JEI's LimitedStringStorage does the same with plain sets, but its tree compares values with equals. It skips
 * a text whose elements happen to equal those of a stored text, and loses what is added to that text later.
 */
public final class SharedTextStorage
    //? if <26.1 {
    <T> implements ISearchStorage<T>
    //?}
{
    //? if <26.1 {
    /** Must keep identity equality. */
    private static final class Elements<T> {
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
    private final GeneralizedSuffixTree<Elements<T>> tree = new GeneralizedSuffixTree<>();
    private int links;

    @Override
    public void put(String text, T value) {
        links++;
        Elements<T> known = texts.get(text);
        if (known != null) {
            known.add(value);
            return;
        }
        Elements<T> added = new Elements<>(value);
        tree.put(text, added);
        texts.put(text, added);
    }

    @Override
    public void getSearchResults(String token, Consumer<Collection<T>> receiver) {
        tree.getSearchResults(token, found -> found.forEach(elements -> receiver.accept(elements.values)));
    }

    @Override
    public void getAllElements(Consumer<Collection<T>> receiver) {
        texts.values().forEach(elements -> receiver.accept(elements.values));
    }

    @Override
    public String statistics() {
        return "SharedTextStorage: " + texts.size() + "/" + links + " texts, " + tree.statistics();
    }
    //?} else {
    /*private SharedTextStorage() {}
    *///?}
}

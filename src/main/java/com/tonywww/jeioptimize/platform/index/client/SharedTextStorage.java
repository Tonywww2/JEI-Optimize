package com.tonywww.jeioptimize.platform.index.client;

//? if <26.1 {
import mezz.jei.core.search.ISearchStorage;

import java.util.Collection;
import java.util.function.Consumer;
//?}

/**
 * A storage with each distinct text stored once. Elements can be added at any time, as in JEI.
 * JEI's LimitedStringStorage does the same with plain sets, but its tree compares values with equals. It skips
 * a text whose elements happen to equal those of a stored text, and loses what is added to that text later.
 */
public final class SharedTextStorage
    //? if <26.1 {
    <T> implements ISearchStorage<T>
    //?}
{
    //? if <26.1 {
    private final SharedTexts<T> texts = new SharedTexts<>();
    private final ISearchStorage<SharedTexts.Elements<T>> storage;

    /** @param empty an empty storage that nothing else uses */
    @SuppressWarnings("unchecked")
    public SharedTextStorage(ISearchStorage<?> empty) {
        storage = (ISearchStorage<SharedTexts.Elements<T>>) empty;
    }

    void reserve(String text) {
        texts.reserve(text, storage::put);
    }

    int bound() {
        return texts.bound();
    }

    @Override
    public void put(String text, T value) {
        if (!texts.hasReservations()) {
            texts.put(text, value, storage::put);
        } else if (!texts.bind(text, value)) {
            // A live alias or a dynamic display name. Keep a single native tree, and never grow
            // the bounded candidate dictionary into a second map of the entire item list.
            storage.put(text, new SharedTexts.Elements<>(value));
        }
    }

    @Override
    public void getSearchResults(String token, Consumer<Collection<T>> receiver) {
        storage.getSearchResults(token, SharedTexts.expand(receiver));
    }

    @Override
    public void getAllElements(Consumer<Collection<T>> receiver) {
        if (texts.hasReservations()) {
            storage.getAllElements(SharedTexts.expand(receiver));
        } else {
            texts.all(receiver);
        }
    }

    @Override
    public String statistics() {
        return texts.hasReservations() ? storage.statistics() : texts.statistics(storage.statistics());
    }
    //?} else {
    /*private SharedTextStorage() {}
    *///?}
}

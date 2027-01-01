package com.tonywww.jeioptimize.core.publication.client;

import java.util.AbstractList;
import java.util.Iterator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Give JEI the entire remaining list. Limit only the iterator used by its dispatch loop, so the
 * native timer, plugin error policy and other mods' wrappers run normally. If that loop was replaced
 * and the iterator hook never fires, JEI processes the whole list and there is no replay.
 */
public final class RuntimePluginSlice<T> extends AbstractList<T> {
    private final List<T> remaining;
    private final BooleanSupplier proceed;
    private int consumed;

    private RuntimePluginSlice(List<T> remaining, BooleanSupplier proceed) {
        this.remaining = remaining;
        this.proceed = proceed;
    }

    @Override public T get(int index) { return remaining.get(index); }
    @Override public int size() { return remaining.size(); }

    public static <T> int dispatch(List<T> remaining, Consumer<List<T>> call, BooleanSupplier proceed) {
        var slice = new RuntimePluginSlice<>(remaining, proceed);
        call.accept(slice);
        return slice.consumed == 0 ? remaining.size() : slice.consumed;
    }

    public <E> Iterator<E> limit(Iterator<E> delegate) {
        return new Iterator<>() {
            @Override public boolean hasNext() {
                return delegate.hasNext() && (consumed == 0 || proceed.getAsBoolean());
            }

            @Override public E next() {
                E next = delegate.next();
                consumed++;
                return next;
            }
        };
    }
}

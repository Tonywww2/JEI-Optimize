package com.tonywww.jeioptimize.core.recipe;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** One immutable registry snapshot per generation call. Never retains stacks or enchantment results. */
public final class GrindstoneCandidates<T> {
    private final List<T> source;
    private final ArrayList<T> retained;
    private int position;
    private boolean observing = true;
    private boolean valid = true;
    private long skipped;

    public GrindstoneCandidates(List<T> source) {
        this.source = source;
        this.retained = new ArrayList<>(source.size());
    }

    public boolean observing() {
        return observing;
    }

    public void record(T actual, boolean stableRejection) {
        if (!observing || position >= source.size() || source.get(position) != actual) {
            valid = false;
            observing = false;
            return;
        }
        position++;
        if (!stableRejection) {
            retained.add(actual);
        }
    }

    public Iterator<T> nextPass(List<T> items, Iterator<T> original) {
        observing = false;
        valid &= source == items && position == items.size();
        if (!valid || retained.size() == position) {
            return original;
        }
        skipped += position - retained.size();
        return retained.iterator();
    }

    public long skipped() {
        return skipped;
    }
}

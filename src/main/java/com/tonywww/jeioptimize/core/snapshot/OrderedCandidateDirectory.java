package com.tonywww.jeioptimize.core.snapshot;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

/**
 * An ordered multimap of identity keys. A row is an occurrence, even when a provider
 * publishes one object more than once. Only the consumer evaluates its predicate.
 */
public final class OrderedCandidateDirectory<K, V> {
    private final List<V> rows;
    private final IdentityHashMap<K, Chain> heads;
    private final int[] next;
    private final BitSet removed;

    private static final class Chain {
        private final int head;
        private int tail;

        Chain(int ordinal) {
            head = tail = ordinal;
        }
    }

    /** Single-use builder. Only a full directory can be published, without copying all rows at handoff. */
    public static final class Builder<K, V> {
        private final ArrayList<V> rows;
        private final IdentityHashMap<K, Chain> heads;
        private final int[] next;
        private boolean sealed;

        public Builder(int size) {
            rows = new ArrayList<>(size);
            heads = new IdentityHashMap<>(Math.min(65536, size));
            next = new int[size];
        }

        public void append(K key, V value) {
            int index = rows.size();
            if (sealed || index >= next.length) {
                throw new IllegalStateException("Candidate directory is full");
            }
            Objects.requireNonNull(key);
            rows.add(Objects.requireNonNull(value));
            Chain chain = heads.get(key);
            if (chain == null) {
                heads.put(key, new Chain(index));
            } else {
                next[chain.tail] = index;
                chain.tail = index;
            }
            next[index] = -1;
        }

        public OrderedCandidateDirectory<K, V> build() {
            return new OrderedCandidateDirectory<>(this);
        }

        private Builder<K, V> populate(Collection<? extends V> values, Function<V, K> key) {
            for (V value : values) {
                append(key.apply(value), value);
            }
            return this;
        }
    }

    public OrderedCandidateDirectory(Collection<? extends V> values, Function<V, K> key) {
        this(new Builder<K, V>(values.size()).populate(values, key));
    }

    private OrderedCandidateDirectory(Builder<K, V> builder) {
        if (builder.sealed || builder.rows.size() != builder.next.length) {
            throw new IllegalStateException("Incomplete or previously consumed candidate directory");
        }
        builder.sealed = true;
        rows = builder.rows;
        heads = builder.heads;
        next = builder.next;
        removed = new BitSet();
    }

    private OrderedCandidateDirectory(OrderedCandidateDirectory<K, V> original, BitSet deleted) {
        rows = original.rows;
        heads = original.heads;
        next = original.next;
        removed = deleted;
    }

    /** Reuse the chains only after comparing the entire current sequence by identity. */
    public OrderedCandidateDirectory<K, V> afterRemovals(Collection<? extends V> current) {
        if (current.size() > rows.size() - removed.cardinality()) {
            return null;
        }
        int ordinal = 0;
        if (removed.isEmpty() && current.size() == rows.size()) {
            // An unchanged catalog is common between preheat and the first consumer.
            // Check every reference, including duplicates, without allocating a deletion map.
            for (V value : current) {
                if (ordinal == rows.size() || rows.get(ordinal++) != value) return null;
            }
            return ordinal == rows.size() ? this : null;
        }
        BitSet deleted = (BitSet) removed.clone();
        for (V value : current) {
            ordinal = deleted.nextClearBit(ordinal);
            while (ordinal < rows.size() && rows.get(ordinal) != value) {
                deleted.set(ordinal++);
                ordinal = deleted.nextClearBit(ordinal);
            }
            if (ordinal == rows.size()) {
                return null;
            }
            ordinal++;
        }
        deleted.set(ordinal, rows.size());
        return new OrderedCandidateDirectory<>(this, deleted);
    }

    public List<V> select(K key) {
        Chain chain = heads.get(key);
        if (chain == null) {
            return List.of();
        }
        var result = new ArrayList<V>(1);
        for (int i = chain.head; i >= 0; i = next[i]) {
            if (!removed.get(i)) {
                result.add(rows.get(i));
            }
        }
        return result;
    }

    public List<V> selectAll(Collection<? extends K> keys) {
        if (keys.isEmpty()) {
            return List.of();
        }
        if (keys.size() == 1) {
            return select(keys.iterator().next());
        }
        BitSet selected = new BitSet();
        for (K key : keys) {
            Chain chain = heads.get(key);
            if (chain != null) {
                for (int i = chain.head; i >= 0; i = next[i]) {
                    selected.set(i);
                }
            }
        }
        selected.andNot(removed);
        var result = new ArrayList<V>(selected.cardinality());
        for (int i = selected.nextSetBit(0); i >= 0; i = selected.nextSetBit(i + 1)) {
            result.add(rows.get(i));
        }
        return result;
    }
}

package com.tonywww.jeioptimize.core.recipe;

import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;

import java.util.AbstractMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * An ephemeral JEI UID row. The first stable key fits inline. Any other key uses the same
 * default fastutil table, in the original insertion order, before it is compared or hashed.
 */
public final class TemporaryRecipeUids extends AbstractMap<Object, Object> {
    public interface Index {
        void jet$temporaryRecipeUids();
    }

    public static final Function<Object, Map<Object, Object>> FACTORY = type -> new TemporaryRecipeUids();

    // Items commonly use Object identity. Never elide plugin-defined hashCode or equals calls.
    private static final ClassValue<Boolean> IDENTITY = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("hashCode").getDeclaringClass() == Object.class
                    && type.getMethod("equals", Object.class).getDeclaringClass() == Object.class;
            } catch (ReflectiveOperationException | LinkageError | SecurityException unavailable) {
                return false;
            }
        }
    };

    private Object first, value;
    private Object2ObjectOpenHashMap<Object, Object> table;

    private static boolean stable(Object key) {
        return key != null && (key instanceof String || IDENTITY.get(key.getClass()));
    }

    private Object2ObjectOpenHashMap<Object, Object> promote() {
        if (table == null) {
            table = new Object2ObjectOpenHashMap<>();
            if (first != null) {
                table.put(first, value);
                first = value = null;
            }
        }
        return table;
    }

    @Override public Object getOrDefault(Object key, Object absent) {
        if (table != null) return table.getOrDefault(key, absent);
        if (first != null && first == key) return value;
        if (first == null && stable(key)) return absent;
        return promote().getOrDefault(key, absent);
    }

    @Override public Object get(Object key) {
        return getOrDefault(key, null);
    }

    @Override public Object put(Object key, Object bucket) {
        if (table != null) return table.put(key, bucket);
        if (first == null ? stable(key) : first == key) {
            Object old = value;
            first = key;
            value = bucket;
            return old;
        }
        return promote().put(key, bucket);
    }

    @Override public void forEach(BiConsumer<? super Object, ? super Object> visitor) {
        Objects.requireNonNull(visitor);
        if (table != null) table.forEach(visitor);
        else if (first != null) visitor.accept(first, value);
    }

    @Override public int size() {
        return table != null ? table.size() : first == null ? 0 : 1;
    }

    @Override public Set<Entry<Object, Object>> entrySet() {
        return promote().entrySet();
    }

    /** The payload is from an audited two-field record. Never retain custom values or mutable lists. */
    public static final class BooleanBuckets {
        private volatile Object exactOnly, groupingOnly, both;

        public Object find(Object exact, Object grouping) {
            if (exact == Boolean.TRUE) {
                return grouping == null ? exactOnly : grouping == Boolean.TRUE ? both : null;
            }
            return exact == null && grouping == Boolean.TRUE ? groupingOnly : null;
        }

        public void observe(Object bucket, Object exact, Object grouping) {
            if (exact == Boolean.TRUE) {
                if (grouping == null) exactOnly = bucket;
                else if (grouping == Boolean.TRUE) both = bucket;
            } else if (exact == null && grouping == Boolean.TRUE) {
                groupingOnly = bucket;
            }
        }
    }
}

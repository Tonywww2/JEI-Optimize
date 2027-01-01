package com.tonywww.jeioptimize.compat.gtceu;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.function.Consumer;

public final class GtceuRecipeRegistrationBatcher {
    public static final int BATCH_SIZE = 8192;

    private GtceuRecipeRegistrationBatcher() {
    }

    public static <T> List<T> prepare(Collection<? extends T> recipes) {
        if (recipes.size() <= BATCH_SIZE) {
            return List.copyOf(recipes);
        }
        return new BatchSnapshot<>(recipes);
    }

    public static boolean isBatched(List<?> recipes) {
        return recipes instanceof BatchSnapshot<?>;
    }

    public static <T> int forEachBatch(List<T> recipes, Consumer<List<T>> registrar) {
        if (!(recipes instanceof BatchSnapshot<T> snapshot)) {
            registrar.accept(recipes);
            return 1;
        }

        snapshot.batches.forEach(registrar);
        return snapshot.batches.size();
    }

    // GTCEu supplies an ordered set. Freeze its order and validate every entry in one traversal
    // before allowing the first registration callback to touch the category.
    private static final class BatchSnapshot<T> extends AbstractList<T> implements RandomAccess {
        private final List<List<T>> batches = new ArrayList<>();
        private final int size;

        private BatchSnapshot(Collection<? extends T> source) {
            int expected = source.size();
            int count = 0;
            List<T> batch = null;
            for (T recipe : source) {
                if (batch == null || batch.size() == BATCH_SIZE) {
                    batch = new ArrayList<>(Math.min(BATCH_SIZE, Math.max(1, expected - count)));
                    batches.add(Collections.unmodifiableList(batch));
                }
                batch.add(Objects.requireNonNull(recipe));
                count++;
            }
            size = count;
        }

        @Override
        public T get(int index) {
            Objects.checkIndex(index, size);
            return batches.get(index / BATCH_SIZE).get(index % BATCH_SIZE);
        }

        @Override
        public int size() {
            return size;
        }
    }
}

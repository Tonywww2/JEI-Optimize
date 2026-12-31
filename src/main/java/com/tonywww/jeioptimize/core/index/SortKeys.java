package com.tonywww.jeioptimize.core.index;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * Sorts by two text stages and a final number after reading each value once. The caller's own comparators rank the
 * distinct texts, so their order, unknown texts and ties stay the caller's.
 */
public final class SortKeys {
    private static final int SECOND_BITS = 15;
    private static final int FIRST_LIMIT = 1 << 31 - SECOND_BITS;

    private SortKeys() {
    }

    /**
     * Same result as {@code values.sort(firstOrder.thenComparing(secondOrder).thenComparingInt(last))}. Each order may
     * depend only on its text. Returns false and leaves the list alone when the numbers do not already ascend or there
     * are too many texts for one key.
     */
    public static <T> boolean sort(List<T> values, Function<T, String> first, Comparator<T> firstOrder,
        Function<T, String> second, Comparator<T> secondOrder, ToIntFunction<T> last) {
        List<T> input = new ArrayList<>(values);
        for (int i = 1, previous = input.isEmpty() ? 0 : last.applyAsInt(input.get(0)); i < input.size(); i++) {
            int current = last.applyAsInt(input.get(i));
            if (current < previous) {
                return false;
            }
            previous = current;
        }
        int[] firstRanks = ranks(input, first, firstOrder, FIRST_LIMIT);
        int[] secondRanks = firstRanks == null ? null : ranks(input, second, secondOrder, 1 << SECOND_BITS);
        if (secondRanks == null) {
            return false;
        }
        // The input position is the low half. It stands for the ascending number and keeps equal values in order.
        long[] keys = new long[input.size()];
        for (int i = 0; i < keys.length; i++) {
            keys[i] = (long) (firstRanks[i] << SECOND_BITS | secondRanks[i]) << 32 | i;
        }
        Arrays.sort(keys);
        for (int i = 0; i < keys.length; i++) {
            values.set(i, input.get((int) keys[i]));
        }
        return true;
    }

    private static <T> int[] ranks(List<T> values, Function<T, String> text, Comparator<T> order, int limit) {
        Map<String, Integer> ids = new HashMap<>();
        List<T> samples = new ArrayList<>();
        int[] ranks = new int[values.size()];
        for (int i = 0; i < ranks.length; i++) {
            T value = values.get(i);
            Integer id = ids.putIfAbsent(text.apply(value), samples.size());
            if (id == null) {
                id = samples.size();
                samples.add(value);
            }
            ranks[i] = id;
        }
        if (samples.size() > limit) {
            return null;
        }
        List<Integer> sorted = new ArrayList<>(ids.values());
        sorted.sort((left, right) -> order.compare(samples.get(left), samples.get(right)));
        int[] rankOf = new int[sorted.size()];
        for (int i = 1; i < rankOf.length; i++) {
            int previous = sorted.get(i - 1);
            int current = sorted.get(i);
            rankOf[current] = rankOf[previous] + (order.compare(samples.get(previous), samples.get(current)) == 0 ? 0 : 1);
        }
        for (int i = 0; i < ranks.length; i++) {
            ranks[i] = rankOf[ranks[i]];
        }
        return ranks;
    }
}

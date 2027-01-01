package com.tonywww.jeioptimize.core.index;

import java.util.Arrays;

/**
 * A saved position is a hint, never an item identity. Each key contains the current signed JEI rank
 * and the original position as a stable tie-breaker. Only this generation's keys leave this class.
 */
public final class SearchFragments {
    public static final int MIN_ROWS = 8_192;
    static final int MAX_ROWS = 262_144;
    static final int PAGE = 2_048;

    private SearchFragments() {}

    public record Order(long[] keys, int reused) {
        public int[] positions() {
            int[] positions = new int[keys.length];
            for (int i = 0; i < keys.length; i++) {
                positions[i] = (int) keys[i];
            }
            return positions;
        }
    }

    public static boolean eligible(int size) {
        return size >= MIN_ROWS && size <= MAX_ROWS;
    }

    static boolean permutation(int[] positions) {
        if (positions.length > MAX_ROWS) {
            return false;
        }
        boolean[] seen = new boolean[positions.length];
        for (int position : positions) {
            if (position < 0 || position >= seen.length || seen[position]) {
                return false;
            }
            seen[position] = true;
        }
        return true;
    }

    /**
     * Keep whole pages in their old order only if they are still strictly increasing, including
     * the boundary with the previous retained page. Dirty pages and additions are sorted together,
     * then merged. This consumes the input array and may return it as the ordered result.
     */
    public static Order sort(long[] input, int[] previous) {
        if (previous == null || !eligible(input.length) || !permutation(previous)) {
            return full(input);
        }
        long[] result = new long[input.length];
        int reused = 0;
        int dirty = input.length;
        for (int start = 0; start < previous.length; start += PAGE) {
            int end = Math.min(start + PAGE, previous.length);
            int checkpoint = reused;
            for (int i = start; i < end; i++) {
                int index = previous[i];
                if (index >= input.length || (reused > 0 && result[reused - 1] >= input[index])) {
                    reused = checkpoint;
                    for (int j = start; j < end; j++) {
                        if (previous[j] < input.length) {
                            result[--dirty] = input[previous[j]];
                        }
                    }
                    break;
                }
                result[reused++] = input[index];
            }
        }
        for (int i = previous.length; i < input.length; i++) {
            result[--dirty] = input[i];
        }
        if (dirty != reused || reused == 0) {
            return full(input);
        }
        if (reused == input.length) {
            return new Order(result, reused);
        }
        Arrays.sort(result, dirty, result.length);
        int left = 0;
        int right = dirty;
        for (int i = 0; i < input.length; i++) {
            input[i] = right == result.length || left < reused && result[left] < result[right]
                ? result[left++] : result[right++];
        }
        return new Order(input, reused);
    }

    private static Order full(long[] input) {
        Arrays.sort(input);
        return new Order(input, 0);
    }
}

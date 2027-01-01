package com.tonywww.jeioptimize.core.recipe.client;

import java.util.ArrayList;
import java.util.List;

/** Exercised by TooltipRecipeLifecycleTest on every supported loader. */
public final class TooltipSharedRecipeIndexTest {
    private TooltipSharedRecipeIndexTest() {}

    public static void verify() {
        var singletons = new SharedRecipeIndex<Object>(true);
        List<Integer> recipe = List.of(1, 2);
        singletons.addLegacy(recipe, keys());
        List<Object> live = singletons.get(null, 1);
        singletons.compact();
        check(singletons.packedCells(null) == 0 && live.get(0) == recipe, "list recipe remains a singleton");
        singletons.addLegacy(null, List.of(1, 2));
        singletons.addLegacy(recipe, List.of(1));
        check(live.size() == 3 && live.get(1) == null && live.get(2) == recipe, "promotion preserves the live view");
        check(singletons.get(null, 2).size() == 2, "shared prefix keeps its independent length");
        verifySharing(false);
        verifySharing(true);
        verifyGroups();
        verifySuspension();
        verifyDenseFallback();
    }

    private static List<Integer> keys() {
        List<Integer> keys = new ArrayList<>();
        for (int i = 0; i < 32; i++) {
            keys.add(i);
        }
        return keys;
    }

    private static void verifySharing(boolean pack) {
        var index = new SharedRecipeIndex<Object>(pack);
        Object first = new Object() {
            @Override public int hashCode() { throw new AssertionError("recipe hash"); }
            @Override public boolean equals(Object other) { throw new AssertionError("recipe equality"); }
        };
        Object second = new Object();
        Object a = new String("equal");
        Object b = new String("equal");
        index.addLegacy(first, keys());
        List<Object> live = index.get(null, 0);
        index.addLegacy(second, keys());
        // Slot 0 has the shortest prefix. Slot 1 alone sees the first suffix, 2 and 3 share a fork.
        index.addLegacy(a, List.of(1));
        index.addLegacy(b, List.of(2, 3));
        index.compact();
        check(index.packedCells(null) == (pack ? 6 : 0), "two physical sequences for 32 keys");
        check(live.size() == 2 && live.get(0) == first && live.get(1) == second, "preserve prefix");
        check(index.get(null, 1).get(2) == a && index.get(null, 2).get(2) == b, "preserve identity");
        List<Object> fork = index.get(null, 3);
        index.addLegacy(a, List.of(3, 3, 0, 0, 100));
        index.addLegacy(b, List.of(0));
        index.compact();
        check(index.packedCells(null) == (pack ? 6 : 0), "runtime additions keep packed base");
        check(fork.size() == 5 && fork.get(2) == b && fork.get(3) == a && fork.get(4) == a, "tail duplicates");
        check(live.size() == 5 && live.get(2) == a && live.get(4) == b, "preexisting view follows append");
        check(index.get(null, 100).get(0) == a && index.get(null, 2).size() == 3, "new keys and untouched keys");
        try {
            fork.remove(0);
            throw new AssertionError("writable lookup");
        } catch (UnsupportedOperationException expected) {
            // The one-list case must stay read-only and live.
        }
    }

    private static void verifyGroups() {
        var index = new SharedRecipeIndex<String>(true);
        String exact = new String("same");
        String grouping = new String("same");
        for (int key : keys()) {
            index.addExact(exact, "item", key);
            index.addGrouping(grouping, "item", key);
            index.addGrouping("group", "item", key);
            index.addExact("other", "fluid", key);
        }
        List<String> live = index.get("item", -1, 0);
        index.compact();
        check(index.packedCells("item") == 0 && index.packedCells("fluid") == 0, "inline singleton rows");
        var merged = index.get("item", 0, 0);
        index.addExact("new exact", "item", 0);
        index.addGrouping("new grouping", "item", 0);
        check(merged.equals(List.of("same", "group")) && merged.get(0) == exact, "exact-first distinct snapshot");
        check(live.size() == 3 && live.get(0) == grouping && live.get(2).equals("new grouping"), "group-only live view");
        check(index.get("item", 0, 1).equals(List.of("same", "new exact", "group")), "independent typed keys");
        check(index.get("fluid", 0).equals(List.of("other")), "other type unaffected");
    }

    private static void verifySuspension() {
        var index = new SharedRecipeIndex<Integer>(true);
        index.addLegacy(1, keys());
        index.addLegacy(2, keys());
        for (int i = 0; i < 600; i++) {
            index.addLegacy(3, List.of(1));
        }
        var live = index.get(null, 1);
        var first = new RecipeIndexCompaction(index::compact);
        int[] steps = { 1 };
        check(!first.advance(() -> steps[0]-- > 0), "split a large posting within the tick budget");
        index.addLegacy(4, List.of(1));
        check(first.advance(() -> true) && index.packedCells(null) == 0, "reject stale row");
        var retry = new RecipeIndexCompaction(index::compact);
        steps[0] = 1;
        check(!retry.advance(() -> steps[0]-- > 0) && live.get(602) == 4, "no partial publication");
        check(retry.advance(() -> true) && index.packedCells(null) == 603, "resume a single physical sequence");
        check(live.size() == 603 && live.get(602) == 4 && index.get(null, 0).size() == 2, "stable long prefix");
    }

    private static void verifyDenseFallback() {
        var index = new SharedRecipeIndex<Object>(true);
        index.addLegacy(new Object(), keys());
        for (int i = 0; i < 400; i++) {
            index.addLegacy(new Object(), List.of(0));
        }
        index.compact();
        check(index.packedCells(null) == 0 && index.get(null, 0).size() == 401, "skip expensive directory");
    }

    private static void check(boolean ok, String label) {
        if (!ok) {
            throw new AssertionError(label);
        }
    }
}

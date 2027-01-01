package com.tonywww.jeioptimize.core.recipe;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;

/** Exercises reference identity, duplicates, missing slots and conservative invalidation without a client. */
public final class TooltipRecipeCandidatesTest {
    private TooltipRecipeCandidatesTest() {}

    public static void verify() {
        verifyCraftingGrid();
        Object first = new String("same");
        Object other = new String("same");
        var input = new ArrayList<>(Arrays.asList(null, first, first, null, other));
        var slots = List.of(input, List.<Object>of(), Arrays.asList(other, null));
        var original = slots.stream().flatMap(List::stream).filter(Objects::nonNull).toList();
        int[] visits = {0};
        var result = RoleIngredients.collect(slots, slot -> {
            visits[0]++;
            return slot;
        });
        check(visits[0] == slots.size(), "single read per slot");
        input.clear();
        same(original, result.iterator());
        check(RoleIngredients.collect(List.of(List.of(first)), s -> s).get(0) == first, "singleton identity");
        check(RoleIngredients.collect(List.of(Arrays.asList(null, null)), s -> s).isEmpty(), "nulls");
        try {
            result.clear();
            throw new AssertionError("published role must be immutable");
        } catch (UnsupportedOperationException expected) {
            // Same constraint as Stream.toList().
        }

        var items = List.of(first, other, first, other, first);
        var candidates = new GrindstoneCandidates<>(items);
        for (int i = 0; i < items.size(); i++) {
            candidates.record(items.get(i), i == 0 || i == 2);
        }
        same(List.of(other, other, first), candidates.nextPass(items, items.iterator()));
        same(List.of(other, other, first), candidates.nextPass(items, items.iterator()));
        check(candidates.skipped() == 4, "skipped constructions");
        var changed = new ArrayList<>(items);
        var originalIterator = changed.iterator();
        check(candidates.nextPass(changed, originalIterator) == originalIterator, "new snapshot");
        same(items, candidates.nextPass(items, items.iterator()));

        var incomplete = new GrindstoneCandidates<>(items);
        incomplete.record(first, true);
        same(items, incomplete.nextPass(items, items.iterator()));
        var mismatched = new GrindstoneCandidates<>(items);
        mismatched.record(other, true);
        check(!mismatched.observing(), "equal but different object");
        same(items, mismatched.nextPass(items, items.iterator()));
    }

    private static void verifyCraftingGrid() {
        // JEI centers narrow and short inputs. Slots never escape its void grid methods.
        for (int[] occupied : new int[][] {
            {}, {4}, {1, 4}, {1, 4, 7}, {3, 4}, {3, 4, 5}, {0, 1, 3, 4}, {0, 1, 3, 4, 6, 7},
            {3, 4, 5, 6, 7, 8}, {0, 1, 2, 3, 4, 5, 6, 7, 8}
        }) {
            var eager = new ArrayList<List<Object>>();
            for (int i = 0; i < 9; i++) {
                eager.add(new ArrayList<>());
            }
            var retained = new ArrayList<List<Object>>();
            var slots = new CraftingInputSlots<List<Object>>(index -> {
                List<Object> slot = new ArrayList<>();
                retained.add(slot);
                return slot;
            });
            for (int index : occupied) {
                Object item = new String("same name");
                var ingredients = Arrays.asList(item, null, item);
                eager.get(index).addAll(ingredients);
                slots.get(index).addAll(ingredients);
                check(slots.get(index) == slots.get(index), "one builder per occupied position");
            }
            same(eager.stream().flatMap(List::stream).filter(Objects::nonNull).toList(),
                RoleIngredients.collect(retained, slot -> slot).iterator());
            check(slots.size() == 9 && retained.size() >= 1 && retained.size() <= occupied.length + 1,
                "keep empty input role without allocating a full grid");
        }
    }

    private static void same(List<?> expected, Iterator<?> actual) {
        for (Object item : expected) {
            check(actual.hasNext() && actual.next() == item, "identity and order");
        }
        check(!actual.hasNext(), "exact length");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

package com.tonywww.jeioptimize.core.snapshot;

import java.util.List;

public final class TooltipCandidateDirectoryTest {
    private record Row(String key, int index) { }

    public static void main(String[] args) {
        String one = new String("one");
        String other = new String("one");
        String two = "two";
        var a = new Row(one, 0);
        var b = new Row(other, 1);
        var c = new Row(two, 2);
        var d = new Row(one, 3);
        var builder = new OrderedCandidateDirectory.Builder<String, Row>(2);
        builder.append(one, a);
        try {
            builder.build();
            throw new AssertionError("Partial directory was published");
        } catch (IllegalStateException incomplete) {
            builder.append(one, d);
        }
        if (!builder.build().select(one).equals(List.of(a, d))) {
            throw new AssertionError("Incremental build changed source order");
        }
        var directory = new OrderedCandidateDirectory<>(List.of(a, b, c, a, d), Row::key);
        if (!directory.select(one).equals(List.of(a, a, d)) || !directory.select(other).equals(List.of(b))
            || !directory.selectAll(List.of(two, one, two)).equals(List.of(a, c, a, d))
            || !directory.selectAll(List.of()).isEmpty()) {
            throw new AssertionError("Candidate matching changed identity, multiplicity or order");
        }
        if (directory.afterRemovals(List.of(a, b, c, a, d)) != directory
            || directory.afterRemovals(List.of(a, b, c, a, new Row(one, 3))) != null) {
            throw new AssertionError("Equal-length catalogs must match every live reference");
        }
        var filtered = directory.afterRemovals(List.of(b, c, a));
        if (filtered == null || !filtered.select(one).equals(List.of(a))
            || !filtered.selectAll(List.of(one, two)).equals(List.of(c, a))
            || !filtered.afterRemovals(List.of()).select(one).isEmpty()
            || filtered.afterRemovals(List.of(c, b)) != null
            || filtered.afterRemovals(List.of(b, c, new Row(one, 0))) != null
            || !directory.select(one).equals(List.of(a, a, d))) {
            throw new AssertionError("Removal reconciliation reused stale or reordered entries");
        }
        // Interleave single-item and array rules. Overlapping alias expansions may include a
        // key multiple times. A repeated source row must still reach the original predicate twice.
        String alias = "alias";
        var aliasRow = new Row(alias, 4);
        var source = List.of(a, aliasRow, b, c, aliasRow, d);
        var merged = new OrderedCandidateDirectory<>(source, Row::key);
        var firstRule = merged.select(one);
        var candidates = merged.selectAll(List.of(two, alias, one, alias, two));
        if (!candidates.equals(List.of(a, aliasRow, c, aliasRow, d))
            || !merged.select(one).equals(firstRule)
            || !merged.afterRemovals(List.of(aliasRow, b, c, d)).selectAll(List.of(two, alias, one, alias))
                .equals(List.of(aliasRow, c, d))) {
            throw new AssertionError("Array aliases changed candidate ordering or invalidated later rules");
        }
    }
}

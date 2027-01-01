package com.tonywww.jeioptimize.platform.recipe.client;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/** No world, loader or installed config. Uses the same ordered name projection as the runtime scope. */
public final class TooltipCategoryProjectionTest {
    private TooltipCategoryProjectionTest() {}

    public static void verify() {
        Object owner = new Object();
        List<String> types = Stream.of("b", "a", "b").toList();
        var calls = new AtomicInteger();
        try (var outer = CategoryProjection.open(owner, types, true)) {
            check(CategoryProjection.activeFor(owner, types) == outer, "outer scope");
            check(CategoryProjection.activeFor(new Object(), types) == null, "different manager");
            check(CategoryProjection.activeFor(owner, types.stream().toList()) == null, "equal but different collection");
            List<String> names = outer.project(() -> {
                check(CategoryProjection.activeFor(owner, types) == null, "reentrant projection");
                calls.incrementAndGet();
                return types.stream().map(String::new).toList();
            });
            List<String> again = outer.project(() -> {
                calls.incrementAndGet();
                return types.stream().map(String::new).toList();
            });
            check(names == again && calls.get() == 2, "unknown getters run, equal names reuse references");
            boolean[] visible = {true, false};
            for (boolean decision : visible) {
                var fresh = outer.project(() -> types.stream().map(String::new).toList());
                var config = new java.util.HashSet<String>();
                if (decision) config.add("b");
                check(fresh.stream().filter(config::contains).count() == (decision ? 2 : 0), "live visibility");
            }
            var reordered = outer.project(() -> Stream.of("b", "b", "a").toList());
            check(reordered != names && reordered.get(1).equals("b"), "ordered equality is required");
            check(outer.project(() -> Stream.of("b", "a").toList()).size() == 2, "removal");
            check(outer.project(() -> Stream.of("b", "a", "b", "c").toList()).size() == 4, "addition");
            try (var inner = CategoryProjection.open(owner, types, true)) {
                check(CategoryProjection.activeFor(owner, types) == inner, "nested scope");
                inner.project(() -> { throw new IllegalArgumentException("expected"); });
                throw new AssertionError("failure must propagate");
            } catch (IllegalArgumentException expected) {
                check(CategoryProjection.activeFor(owner, types) == outer, "exception restores outer scope");
            }
        }
        check(CategoryProjection.activeFor(owner, types) == null, "world boundary");
        try (var unstable = CategoryProjection.open(owner, new ArrayList<>(types), true)) {
            List<String> first = unstable.project(() -> types.stream().toList());
            check(first != unstable.project(() -> types.stream().toList()), "mutable source cannot bind");
        }
        try (var baseline = CategoryProjection.open(owner, types, false)) {
            List<String> first = baseline.project(() -> types.stream().toList());
            check(first != baseline.project(() -> types.stream().toList()), "disabled");
        }
        try (var stable = CategoryProjection.open(owner, Stream.empty().toList(), true)) {
            var first = stable.project(() -> Stream.<String>empty().toList());
            check(stable.project(() -> { throw new AssertionError("redundant pure getter"); }) == first,
                "known immutable source within scope");
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

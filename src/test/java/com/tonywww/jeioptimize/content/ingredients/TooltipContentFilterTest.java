package com.tonywww.jeioptimize.content.ingredients;

import com.tonywww.jeioptimize.compat.tconstruct.TinkersIngredientPrefilter;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class TooltipContentFilterTest {
    public static void main(String[] args) {
        var input = List.of(0, 1, 2, 1, 3);
        check(ContentListFilter.withoutMatches(input, i -> false) == input, "no unnecessary copy");
        check(ContentListFilter.withoutMatches(input, i -> i == 1).equals(List.of(0, 2, 3)),
            "remove duplicates and preserve prefix and order");
        check(ContentListFilter.withoutMatches(input, i -> i == 0 || i == 3).equals(List.of(1, 2, 1)),
            "remove first and last without mutating the source");
        check(ContentListFilter.withoutMatches(input, i -> true).isEmpty(), "remove every entry");

        Set<String> patterns = Set.of("example", "example:tools", "extra:items");
        var unused = new HashSet<>(patterns);
        check(CreativeTabFilter.matches(patterns, unused, "example:tools") && unused.equals(Set.of("extra:items")),
            "overlapping namespace and ID both matched");
        check(CreativeTabFilter.matches(patterns, unused, "example:blocks"), "namespace applies to all tabs");
        check(!CreativeTabFilter.matches(patterns, unused, "extra:blocks"), "exact tab only");
        check(TinkersIngredientPrefilter.configuredTagIds("#Extra:Parts, extra:parts, , #tconstruct:parts")
            .equals(List.of("tconstruct:modifiable", "tconstruct:parts", "extra:parts")), "tag normalization");
        System.out.println("TooltipContentFilterTest passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

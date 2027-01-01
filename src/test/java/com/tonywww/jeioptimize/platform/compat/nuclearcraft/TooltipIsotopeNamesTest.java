package com.tonywww.jeioptimize.platform.compat.nuclearcraft;

import java.util.List;

public final class TooltipIsotopeNamesTest {
    public static void main(String[] args) {
        String[] suffixes = {"_oxide", "_solution"};
        var names = new IsotopeNames(List.of("americium/241", "uranium/235"), suffixes);
        suffixes[0] = "_other";
        if (!names.contains("americium/241") || !names.contains("uranium/235_oxide")
            || !names.contains("americium/241_solution") || names.contains("uranium/235_other")
            || names.contains("americium/24") || names.contains("americium/241_solution_solution")) {
            throw new AssertionError("Unexpected isotope variant");
        }
    }
}

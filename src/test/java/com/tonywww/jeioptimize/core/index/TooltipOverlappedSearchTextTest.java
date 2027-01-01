package com.tonywww.jeioptimize.core.index;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class TooltipOverlappedSearchTextTest {
    static void verify() {
        Locale turkish = Locale.forLanguageTag("tr");
        PreparedSearchText text = new PreparedSearchText(turkish);
        text.prepareMod("iron_tools", "Iron Tools");
        text.prepareMod("create", "Create");
        check(text.abbreviations("Iron Tools").equals(List.of("IT", "IrTo")), "JEI short mod names");
        check(text.abbreviations("Create").equals(List.of()), "one word");
        check(text.abbreviations("Other") == null, "unknown display name falls back");
        check(text.lowercaseEnglish("Iron Tools").equals("iron tools"), "tooltip keeps spaces");
        Set<String> live = new HashSet<>(List.of("Iron Tools", "iron_tools", "IT", "New\t Alias", "NewAlias"));
        for (Locale locale : List.of(Locale.ROOT, turkish)) {
            Set<String> expected = new HashSet<>();
            for (String item : live) {
                expected.add(item.toLowerCase(locale).replaceAll("\\s", ""));
            }
            Set<String> actual = new HashSet<>();
            check(text.normalizeNames(live, actual, locale) && List.copyOf(expected).equals(List.copyOf(actual)),
                "match live aliases, case, collisions and iteration order");
            actual.clear();
            check(text.normalizeNames(Set.of("iron_tools"), actual, locale) && actual.equals(Set.of("iron_tools")),
                "removed names and aliases do not reappear");
        }
        Set<String> output = new HashSet<>();
        check(!text.normalizeNames(live, output, Locale.GERMAN) && output.isEmpty(), "changed locale");
        check(!text.normalizeNames(new LinkedHashSet<>(List.of("IT", "x".repeat(257))), output, Locale.ROOT)
            && output.isEmpty(), "no partial result on fallback");
        String key = new String("id");
        text.prepareRegistryKey(key, "demo:prop");
        check(text.registryKeyText(key).equals("demo:prop") && text.registryKeyText(new String("id")) == null,
            "registry text reuse requires the same immutable key");
        PreparedSearchText items = new PreparedSearchText(Locale.ENGLISH, turkish);
        String expected = "Iron Ingot".toLowerCase(turkish);
        check(expected.equals(items.prepareDisplayName("Iron Ingot")), "item locale is independent from the system");
        check(expected.equals(items.displayName(new String("Iron Ingot"), turkish)), "match live display name");
        check(items.displayName("Iron Ingot", Locale.US) == null && items.displayName("Iron Ingot (custom)", turkish) == null,
            "locale changes and edited items fall back");
        check(items.prepareDisplayName("Iron Ingot") == null && items.prepareDisplayName("%s Ingot") == null
            && items.prepareDisplayName("\u00a7aIron") == null && items.displayNameCount() == 1,
            "skip repeated, parameterized and formatted translation candidates");
    }

    private static void check(boolean result, String message) {
        if (!result) {
            throw new AssertionError(message);
        }
    }
}

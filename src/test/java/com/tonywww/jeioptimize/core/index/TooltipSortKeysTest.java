package com.tonywww.jeioptimize.core.index;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

public final class TooltipSortKeysTest {
    private record Item(String mod, String type, int created) {
    }

    public static void main(String[] arguments) {
        // As in JEI: a text missing from the list ranks last, together with every other missing text.
        List<String> modOrder = List.of("Minecraft", "Zeta", "Alpha", "AaBB", "BBAa", "\u4e2d\u6587");
        List<String> typeOrder = List.of("item", "fluid");
        Comparator<Item> mods = Comparator.comparingInt(item -> index(modOrder, item.mod()));
        Comparator<Item> types = Comparator.comparingInt(item -> index(typeOrder, item.type()));
        Comparator<Item> nativeOrder = mods.thenComparing(types).thenComparingInt(Item::created);
        String[] modNames = {"Minecraft", "Zeta", "Alpha", "AaBB", "BBAa", "\u4e2d\u6587", "missing.one", "missing.two", ""};
        String[] typeNames = {"item", "fluid", "chemical", "energy"};
        Random random = new Random(1709);
        for (int round = 0; round < 400; round++) {
            List<Item> input = new ArrayList<>();
            int created = random.nextInt(3) - 1;
            for (int i = 0, size = random.nextInt(200); i < size; i++) {
                input.add(new Item(new String(modNames[random.nextInt(modNames.length)]), typeNames[random.nextInt(4)], created));
                created += random.nextInt(3);
            }
            List<Item> expected = new ArrayList<>(input);
            expected.sort(nativeOrder);
            List<Item> actual = new ArrayList<>(input);
            require(SortKeys.sort(actual, Item::mod, mods, Item::type, types, Item::created), "Refused ascending numbers");
            requireSame(expected, actual);
        }

        List<Item> descending = new ArrayList<>(List.of(new Item("Zeta", "item", 2), new Item("Alpha", "item", 1)));
        List<Item> before = List.copyOf(descending);
        require(!SortKeys.sort(descending, Item::mod, mods, Item::type, types, Item::created), "Accepted descending numbers");
        requireSame(before, descending);

        List<Item> many = new ArrayList<>();
        for (int i = 0; i <= 1 << 15; i++) {
            many.add(new Item("Zeta", "type" + i, i));
        }
        before = List.copyOf(many);
        require(!SortKeys.sort(many, Item::mod, mods, Item::type, Comparator.comparing(Item::type), Item::created),
            "Accepted more types than a key holds");
        requireSame(before, many);
        many.remove(many.size() - 1);
        List<Item> expected = new ArrayList<>(many);
        expected.sort(mods.thenComparing(Item::type).thenComparingInt(Item::created));
        require(SortKeys.sort(many, Item::mod, mods, Item::type, Comparator.comparing(Item::type), Item::created), "Refused a full key");
        requireSame(expected, many);
        System.out.println("TooltipSortKeysTest passed: 400 random lists and the key limits");
    }

    private static int index(List<String> order, String text) {
        int index = order.indexOf(text);
        return index < 0 ? Integer.MAX_VALUE : index;
    }

    private static void requireSame(List<Item> expected, List<Item> actual) {
        require(expected.size() == actual.size(), "Size changed");
        for (int i = 0; i < expected.size(); i++) {
            require(expected.get(i) == actual.get(i), "Order differs at " + i);
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

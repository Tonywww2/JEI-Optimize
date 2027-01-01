package com.tonywww.jeioptimize.platform.index.client;

import com.tonywww.jeioptimize.core.index.TooltipSearchIndex;
import com.tonywww.jeioptimize.core.snapshot.TooltipSearchSnapshot;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Random;

public final class TooltipBackendTest {
    public static void main(String[] arguments) throws Exception {
        boolean modern = TooltipBackendTest.class.getClassLoader()
            .getResource("mezz/jei/core/search/suffixtree/GeneralizedSuffixTree.class") == null;
        int compared = 0;
        for (boolean shareTexts : new boolean[] {false, true}) {
            compared += compareWithReference(modern, shareTexts);
        }
        checkSharedTexts(modern);
        //? if <26.1 {
        checkSharedStorage();
        //?}
        System.out.println("TooltipBackendTest passed: " + compared + " native substring comparisons");
    }

    private static int compareWithReference(boolean modern, boolean shareTexts) throws Exception {
        TooltipSearchBackend backend = new TooltipSearchBackend(modern, shareTexts);
        List<TooltipSearchSnapshot> snapshots = new ArrayList<>();
        Random random = new Random(8192);
        for (int ordinal = 0; ordinal < 320; ordinal++) {
            // "Aa" and "BB" have equal hashes, and so has every pairing of them.
            String colliding = (ordinal & 1) == 0 ? "AaBB-key" : "BBAa-key";
            String common = "common-" + ordinal % 7;
            String text = "prefix-" + random.nextInt(40) + "-\u4e2d\u6587-" + ordinal + "-suffix";
            List<String> texts = List.of(text, " shared ", common, "a common-" + ordinal % 3, colliding,
                "\ud83d\ude00 \u0130", text);
            snapshots.add(new TooltipSearchSnapshot(ordinal, texts));
            for (String value : texts) {
                backend.put(value, ordinal);
            }
        }
        backend.freeze();
        TooltipSearchIndex reference = TooltipSearchIndex.build(snapshots, false);
        List<String> queries = new ArrayList<>(reference.validationTokens(2000));
        queries.addAll(List.of("shared", " ", "x-1", "300", "Suffix", "\u6587", "missing", "common", "common-1", "n-2",
            "AaBB", "BBAa", "Aa", "\ud83d", "\ude00 ", "\u0130", "i", ""));
        for (String query : queries) {
            BitSet found = backend.search(query);
            if (!found.equals(reference.search(query))) {
                throw new AssertionError("Native suffix index differs: " + query + ", shareTexts=" + shareTexts);
            }
            found.clear();
            if (!backend.search(query).equals(reference.search(query))) {
                throw new AssertionError("A caller changed the index through its result: " + query);
            }
        }
        return queries.size();
    }

    private static void checkSharedTexts(boolean modern) throws Exception {
        TooltipSearchBackend backend = new TooltipSearchBackend(modern, true);
        backend.put("same", 5);
        backend.put(new String("same"), 70000);
        backend.put("other same", 5);
        expectIllegalState(() -> backend.search("same"));
        backend.freeze();
        backend.freeze();
        expectIllegalState(() -> backend.put("late", 1));
        BitSet expected = new BitSet();
        expected.set(5);
        expected.set(70000);
        if (!backend.search("same").equals(expected) || !backend.sharing().equals(", tooltipTexts=2/3")) {
            throw new AssertionError("Shared text lost an element: " + backend.search("same") + backend.sharing());
        }
        TooltipSearchBackend empty = new TooltipSearchBackend(modern, true);
        empty.freeze();
        if (!empty.search("same").isEmpty()) {
            throw new AssertionError("Empty index matched");
        }
    }

    //? if <26.1 {
    /** The storage for JEI's own search, which is searched and extended in any order. */
    private static void checkSharedStorage() {
        var shared = new SharedTextStorage<Object>(new mezz.jei.core.search.suffixtree.GeneralizedSuffixTree<>());
        var plain = new mezz.jei.core.search.suffixtree.GeneralizedSuffixTree<Object>();
        shared.reserve("orphaned translation");
        shared.reserve("logs");
        shared.reserve("logs");
        shared.getAllElements(values -> { throw new AssertionError("Unbound candidate enumerated"); });
        shared.getSearchResults("orphaned", values -> { throw new AssertionError("Unbound candidate matched"); });
        shared.put(new String("logs"), 41);
        plain.put("logs", 41);
        shared.put("logs", 42);
        plain.put("logs", 42);
        shared.put("new dynamic name", 43);
        plain.put("new dynamic name", 43);
        java.util.Set<Object> live = new java.util.HashSet<>();
        shared.getAllElements(live::addAll);
        if (shared.bound() != 1 || !found(shared, "ogs").equals(found(plain, "ogs"))
            || !found(shared, "translation").isEmpty() || !live.equals(java.util.Set.of(41, 42, 43))) {
            throw new AssertionError("Only a matching live name may bind a prepared posting");
        }
        Random random = new Random(4096);
        String[] words = {"logs", "log", "minecraft:logs", "forge:logs", "Aa", "BB", "\u4e2d\u6587", "\ud83d\ude00", " ", ""};
        for (int step = 0; step < 3000; step++) {
            // Equal strings must not be told apart, and equal values must not be mistaken for each other.
            String text = words[random.nextInt(words.length)] + words[random.nextInt(words.length)] + random.nextInt(9);
            Object value = List.of(step % 400);
            shared.put(text, value);
            plain.put(new String(text), value);
            if (step % 10 == 0) {
                int from = random.nextInt(text.length());
                String token = text.substring(from, from + 1 + random.nextInt(text.length() - from));
                if (!found(shared, token).equals(found(plain, token))) {
                    throw new AssertionError("Shared storage differs after " + step + " writes: " + token);
                }
            }
        }
        var small = new SharedTextStorage<String>(new mezz.jei.core.search.suffixtree.GeneralizedSuffixTree<>());
        small.put("minecraft:logs", "oak");
        small.put("forge:logs", "oak");
        small.put("forge:logs", "modded");
        java.util.Set<String> all = new java.util.HashSet<>();
        small.getAllElements(all::addAll);
        if (!found(small, "logs").equals(java.util.Set.of("oak", "modded")) || !all.equals(java.util.Set.of("oak", "modded"))
            || !small.statistics().startsWith("SharedTextStorage: 2/3 texts")) {
            throw new AssertionError("A text with the same first element was lost");
        }
    }

    private static <T> java.util.Set<T> found(mezz.jei.core.search.ISearchStorage<T> storage, String token) {
        java.util.Set<T> result = new java.util.HashSet<>();
        storage.getSearchResults(token, result::addAll);
        return result;
    }
    //?}

    private static void expectIllegalState(Runnable action) {
        try {
            action.run();
        } catch (IllegalStateException expected) {
            return;
        }
        throw new AssertionError("Expected a rejected call");
    }
}

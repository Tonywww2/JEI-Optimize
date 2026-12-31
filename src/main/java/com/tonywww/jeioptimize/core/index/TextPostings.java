package com.tonywww.jeioptimize.core.index;

import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.function.ObjIntConsumer;

/**
 * Sends each distinct final text of one build to the backing index once and keeps every element that
 * produced it. A single writer calls {@link #add}. After {@link #freeze()} the postings are read-only.
 * Texts are compared in full and never normalized here.
 */
public final class TextPostings {
    private final ObjIntConsumer<String> index;
    private Map<String, Integer> textIds = new HashMap<>();
    private int[] linkTexts = new int[1024];
    private int[] linkOrdinals = new int[1024];
    private int texts;
    private int links;
    private int[] offsets;
    private int[] postings;

    public TextPostings(ObjIntConsumer<String> index) {
        this.index = index;
    }

    public void add(int ordinal, String text) {
        if (offsets != null) {
            throw new IllegalStateException("Text postings are frozen");
        }
        Integer id = textIds.get(text);
        if (id == null) {
            id = texts;
            index.accept(text, id);
            textIds.put(text, id);
            texts++;
        }
        if (links == linkTexts.length) {
            linkTexts = Arrays.copyOf(linkTexts, links * 2);
            linkOrdinals = Arrays.copyOf(linkOrdinals, links * 2);
        }
        linkTexts[links] = id;
        linkOrdinals[links++] = ordinal;
    }

    /** Groups the ordinals by text in their original order, then drops the dictionary and both work arrays. */
    public void freeze() {
        if (offsets != null) {
            return;
        }
        int[] starts = new int[texts + 1];
        for (int link = 0; link < links; link++) {
            starts[linkTexts[link] + 1]++;
        }
        for (int text = 0; text < texts; text++) {
            starts[text + 1] += starts[text];
        }
        int[] next = Arrays.copyOf(starts, texts);
        int[] grouped = new int[links];
        for (int link = 0; link < links; link++) {
            grouped[next[linkTexts[link]]++] = linkOrdinals[link];
        }
        postings = grouped;
        offsets = starts;
        textIds = null;
        linkTexts = null;
        linkOrdinals = null;
    }

    /** Every element ordinal of the given texts. The caller owns the result. */
    public BitSet expand(BitSet matches) {
        if (offsets == null) {
            throw new IllegalStateException("Text postings are not frozen");
        }
        BitSet ordinals = new BitSet();
        for (int text = matches.nextSetBit(0); text >= 0; text = matches.nextSetBit(text + 1)) {
            for (int link = offsets[text]; link < offsets[text + 1]; link++) {
                ordinals.set(postings[link]);
            }
        }
        return ordinals;
    }

    public int texts() {
        return texts;
    }

    public int links() {
        return links;
    }
}

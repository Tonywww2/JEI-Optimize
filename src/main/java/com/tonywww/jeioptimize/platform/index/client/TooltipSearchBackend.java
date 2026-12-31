package com.tonywww.jeioptimize.platform.index.client;

import com.tonywww.jeioptimize.core.index.TextPostings;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.BitSet;
import java.util.ArrayList;
import java.util.Collection;
import java.util.function.Consumer;

public final class TooltipSearchBackend {
    private final Object storage;
    private final MethodHandle put;
    private final MethodHandle query;
    private final ArrayList<Integer> ordinals = new ArrayList<>();
    /** Null unless equal texts share one tree entry. */
    private final TextPostings postings;

    /** Text sharing is an experiment: {@code -Djet.tooltipTextDedup=true} turns it on for one run. */
    public TooltipSearchBackend(boolean modern) throws ReflectiveOperationException {
        this(modern, Boolean.getBoolean("jet.tooltipTextDedup"));
    }

    TooltipSearchBackend(boolean modern, boolean shareTexts) throws ReflectiveOperationException {
        postings = shareTexts ? new TextPostings(this::putNative) : null;
        String name = modern ? "mezz.jei.common.search.GeneralizedSuffixTreeSearchStorage"
            : "mezz.jei.core.search.suffixtree.GeneralizedSuffixTree";
        Class<?> type = Class.forName(name);
        MethodHandles.Lookup lookup = MethodHandles.publicLookup();
        put = lookup.findVirtual(type, "put", MethodType.methodType(void.class, String.class, Object.class));
        query = lookup.findVirtual(type, "getSearchResults", MethodType.methodType(void.class, String.class, Consumer.class));
        try {
            storage = lookup.findConstructor(type, MethodType.methodType(void.class)).invoke();
        } catch (Throwable failure) {
            throw propagate(failure);
        }
    }

    public void put(String text, int ordinal) {
        if (postings == null) {
            putNative(text, ordinal);
        } else {
            postings.add(ordinal, text);
        }
    }

    /** Ends the build. Later calls do nothing. A shared-text index can be searched only after this. */
    public void freeze() {
        if (postings != null) {
            postings.freeze();
        }
    }

    private void putNative(String text, int ordinal) {
        while (ordinals.size() <= ordinal) {
            ordinals.add(Integer.valueOf(ordinals.size()));
        }
        try {
            put.invoke(storage, text, ordinals.get(ordinal));
        } catch (Throwable failure) {
            throw propagate(failure);
        }
    }

    public BitSet search(String token) {
        BitSet result = new BitSet();
        if (token.isEmpty()) {
            return result;
        }
        Consumer<Collection<Integer>> receiver = values -> values.forEach(result::set);
        try {
            query.invoke(storage, token, receiver);
        } catch (Throwable failure) {
            throw propagate(failure);
        }
        return postings == null ? result : postings.expand(result);
    }

    /** What text sharing saved, or an empty string when it is off. */
    public String sharing() {
        return postings == null ? "" : ", tooltipTexts=" + postings.texts() + "/" + postings.links();
    }

    static RuntimeException propagate(Throwable failure) {
        if (failure instanceof Error error) {
            throw error;
        }
        return failure instanceof RuntimeException runtime ? runtime : new IllegalStateException(failure);
    }
}
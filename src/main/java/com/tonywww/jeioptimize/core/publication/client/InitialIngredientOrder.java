package com.tonywww.jeioptimize.core.publication.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.index.client.OverlappedSearchText;
import com.tonywww.jeioptimize.platform.runtime.client.ClientContext;
import mezz.jei.gui.ingredients.IListElement;
import mezz.jei.gui.search.IElementSearch;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/** One speculative empty-query permutation. No mod callbacks or live element reads on the worker. */
public final class InitialIngredientOrder {
    private static final AtomicReference<Plan> PENDING = new AtomicReference<>();
    private record Plan(long generation, long revision, String language, IElementSearch search, IListElement<?>[] elements,
                        CompletableFuture<long[]> sorted) {
        boolean current() {
            return JeiOptRuntimeState.isCurrent(generation) && ResourceRevision.current() == revision
                && language.equals(ClientContext.language());
        }
    }

    static void prepare(long generation, IElementSearch search) {
        if (!JeiOptFeatureFlags.backgroundSort() || !JeiOptRuntimeState.isCurrent(generation)
            || !ClientContext.isSameThread() || !JeiOptExecutors.isJeiStartRunning()) {
            return;
        }
        long revision = ResourceRevision.current();
        try (var phase = StartupProfile.phase("sort-snapshot")) {
            String language = ClientContext.language();
            var all = search.getAllIngredients();
            if (all.size() < 1024) {
                return;
            }
            IListElement<?>[] elements = all.toArray(IListElement<?>[]::new);
            long[] keys = new long[elements.length];
            for (int i = 0; i < elements.length; i++) {
                IListElement<?> element = elements[i];
                if (!"mezz.jei.gui.ingredients.ListElement".equals(element.getClass().getName())) {
                    return;
                }
                // JEI has already run the configured mod/type/name stages and assigned these ranks.
                keys[i] = ((long) element.getSortedIndex() << 32) | i;
            }
            if (!JeiOptRuntimeState.isCurrent(generation) || revision != ResourceRevision.current()) {
                return;
            }
            var prefetched = OverlappedSearchText.orderCache(generation, revision);
            var cache = prefetched != null && prefetched.matchesLanguage(language) ? prefetched : null;
            if (phase != null) {
                phase.count = elements.length;
                phase.detail = cache != null ? "prefetched" : prefetched != null ? "language"
                    : Boolean.getBoolean("jet.persistSearchFragments") ? "no-prefetch" : "disabled";
            }
            String backend = search.getClass().getName();
            var sorted = JeiOptExecutors.supplyAsync(() -> {
                try (var sort = StartupProfile.phase("sort-worker")) {
                    if (sort != null) {
                        sort.generation = generation;
                        sort.count = keys.length;
                    }
                    if (cache != null) {
                        return cache.sort(keys, backend);
                    }
                    Arrays.sort(keys);
                    return keys;
                }
            });
            JeiOptRuntimeState.track(generation, sorted);
            Plan plan = new Plan(generation, revision, language, search, elements, sorted);
            PENDING.set(plan);
            if (!JeiOptRuntimeState.isCurrent(generation)) {
                PENDING.compareAndSet(plan, null);
            }
        } catch (RuntimeException | LinkageError unsupported) {
            ModInfo.LOGGER.debug("Skipping speculative JEI sort", unsupported);
        }
    }

    public static void clear(long generation) {
        Plan plan = PENDING.get();
        if (plan != null && plan.generation == generation && PENDING.compareAndSet(plan, null)) {
            plan.sorted.cancel(false);
        }
    }

    public static InitialIngredientOrder take(IElementSearch search) {
        Plan plan = PENDING.get();
        if (plan == null || plan.search != search || !ClientContext.isSameThread() || !PENDING.compareAndSet(plan, null)) {
            return null;
        }
        String reason = !plan.current() ? "stale" : !plan.sorted.isDone() ? "late-sort"
            : plan.sorted.isCompletedExceptionally() ? "failed-sort" : "ready";
        if (StartupProfile.active()) {
            ModInfo.LOGGER.info("JET initial order generation={} revision={} result={}", plan.generation, plan.revision, reason);
        }
        if (!"ready".equals(reason)) {
            plan.sorted.cancel(false);
            return null;
        }
        return new InitialIngredientOrder(plan);
    }

    private final Plan plan;

    private InitialIngredientOrder(Plan plan) {
        this.plan = plan;
    }

    public List<IListElement<?>> apply(List<IListElement<?>> visible, Comparator<IListElement<?>> comparator) {
        try (var phase = StartupProfile.phase("sort-verify")) {
            var ordered = plan.current() ? rebind(plan.elements, plan.sorted.getNow(null), visible, comparator) : null;
            if (!plan.current()) ordered = null;
            if (phase != null) {
                phase.count = visible.size();
                phase.detail = ordered == null ? "fallback" : "accepted";
            }
            return ordered;
        }
    }

    /** Match the real filtered stream by identity. A changed order, new element or changed comparator
     * falls back to JEI. Visibility changes alone can safely reuse the permutation. */
    static <T> List<T> rebind(T[] snapshot, long[] keys, List<T> visible, Comparator<T> comparator) {
        if (keys == null || keys.length != snapshot.length || visible.size() > snapshot.length) {
            return null;
        }
        byte[] keep = new byte[snapshot.length];
        int cursor = 0;
        for (int i = 0; i < snapshot.length && cursor < visible.size(); i++) {
            if (snapshot[i] == visible.get(cursor)) {
                keep[i] = 1;
                cursor++;
            }
        }
        if (cursor != visible.size()) {
            return null;
        }
        List<T> result = new ArrayList<>(cursor);
        int previous = -1;
        for (long key : keys) {
            int index = (int) key;
            if (index < 0 || index >= keep.length || keep[index] == 2) return null;
            boolean present = keep[index] == 1;
            keep[index] = 2;
            if (!present) continue;
            if (previous >= 0) {
                int order = comparator.compare(snapshot[previous], snapshot[index]);
                if (order > 0 || order == 0 && previous > index) {
                    return null;
                }
            }
            result.add(snapshot[index]);
            previous = index;
        }
        return result.size() == visible.size() ? result : null;
    }
}

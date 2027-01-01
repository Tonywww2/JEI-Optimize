package com.tonywww.jeioptimize.core.index.client;

import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.JeiOptStartupProgressState;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.platform.index.client.TooltipUseProfile;
import com.tonywww.jeioptimize.platform.index.client.JecSearchBuild;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IIngredientVisibility;
import mezz.jei.gui.ingredients.IListElement;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.search.ElementPrefixParser;
import mezz.jei.gui.search.IElementSearch;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/**
 * Populates one isolated JEI search incrementally on client ticks. Visibility, tooltip, tag,
 * creative-tab, and color helpers all stay on the client thread, and the deadline is checked after
 * every element.
 */
public final class AsyncIngredientFilterBuilder {

    // Identity matters: third-party searches need not implement cheap or stable equality.
    private static final Map<CompletableFuture<IElementSearch>, IElementSearch> IN_FLIGHT = new IdentityHashMap<>();

    private AsyncIngredientFilterBuilder() {
    }

    public static CompletableFuture<IElementSearch> buildBudgetedAsync(
        List<? extends IListElementInfo<?>> elements,
        IIngredientVisibility ingredientVisibility,
        IElementSearch search,
        ElementAppender elementAppender,
        int requestedChunkSize,
        long generation
    ) {
        return buildBudgetedAsync(elements, ingredientVisibility, search, elementAppender, requestedChunkSize, generation, null);
    }

    public static CompletableFuture<IElementSearch> buildBudgetedAsync(
        List<? extends IListElementInfo<?>> elements,
        IIngredientVisibility ingredientVisibility,
        IElementSearch search,
        ElementAppender elementAppender,
        int requestedChunkSize,
        long generation,
        ElementPrefixParser parser
    ) {
        return buildBudgetedAsync(elements, visibilityRule(ingredientVisibility), search,
            elementAppender, requestedChunkSize, generation, parser);
    }

    /** The plain ingredient-visibility rule, for JEI builds that have no type-level hiding. */
    public static HiddenStateUpdater visibilityRule(IIngredientVisibility ingredientVisibility) {
        return element -> updateHiddenState(element, ingredientVisibility);
    }

    /**
     * Uses the filter's own hidden-state rule. Newer JEI builds also hide whole ingredient types, which a
     * plain {@link IIngredientVisibility} check would undo.
     */
    public static CompletableFuture<IElementSearch> buildBudgetedAsync(
        List<? extends IListElementInfo<?>> elements,
        HiddenStateUpdater hiddenStateUpdater,
        IElementSearch search,
        ElementAppender elementAppender,
        int requestedChunkSize,
        long generation,
        ElementPrefixParser parser
    ) {
        return buildBudgetedAsync(elements, hiddenStateUpdater, search, elementAppender, requestedChunkSize, generation,
            parser, null);
    }

    public static CompletableFuture<IElementSearch> buildBudgetedAsync(
        List<? extends IListElementInfo<?>> elements,
        HiddenStateUpdater hiddenStateUpdater,
        IElementSearch search,
        ElementAppender elementAppender,
        int requestedChunkSize,
        long generation,
        ElementPrefixParser parser,
        BooleanSupplier beforeBatch
    ) {
        return buildBudgetedAsync(elements, hiddenStateUpdater, search, elementAppender, requestedChunkSize,
            generation, parser, beforeBatch, null);
    }

    public static CompletableFuture<IElementSearch> buildBudgetedAsync(
        List<? extends IListElementInfo<?>> elements, HiddenStateUpdater hiddenStateUpdater,
        IElementSearch search, ElementAppender elementAppender, int requestedChunkSize,
        long generation, ElementPrefixParser parser, BooleanSupplier beforeBatch, JecSearchBuild jec
    ) {
        int chunkSize = Math.max(1, requestedChunkSize);
        int chunkCount = (elements.size() + chunkSize - 1) / chunkSize;
        CompletableFuture<IElementSearch> future = new CompletableFuture<>();
        synchronized (IN_FLIGHT) {
            if (!JeiOptRuntimeState.isCurrent(generation)) {
                future.cancel(false);
                return future;
            }
            if (search != null && IN_FLIGHT.containsValue(search)) {
                throw new IllegalStateException("JEI search already has a pending writer");
            }
            IN_FLIGHT.put(future, search);
        }
        future.whenComplete((result, failure) -> {
            synchronized (IN_FLIGHT) {
                IN_FLIGHT.remove(future);
            }
        });
        JeiOptRuntimeState.track(generation, future);
        if (future.isDone()) {
            return future;
        }

        TooltipSearchShadow shadow;
        try {
            shadow = elements.isEmpty() ? null : TooltipSearchShadow.create(generation, parser, elements.size());
        } catch (RuntimeException | Error failure) {
            future.completeExceptionally(failure);
            throw failure;
        }
        if (shadow != null || jec != null) {
            future.whenComplete((result, failure) -> {
                if (failure != null) {
                    if (shadow != null) shadow.cancel();
                    if (jec != null) jec.cancel();
                }
            });
        }
        JeiOptStartupProgressState.registerBuild(generation, chunkCount, elements.size());
        JeiOptClientTickQueue.enqueueIndex(generation, future, "extract", new BooleanSupplier() {
            // The tick queue owns this cursor exclusively on the client thread.
            private int nextIndex;
            private final AdaptiveIndexSchedule schedule =
                !elements.isEmpty() && JeiOptFeatureFlags.adaptiveScheduling() ? new AdaptiveIndexSchedule() : null;
            private final TooltipUseProfile tooltips = StartupProfile.active() ? new TooltipUseProfile() : null;

            @Override
            public boolean getAsBoolean() {
                try {
                    if (beforeBatch != null && !JeiOptClientTickQueue.inExtraFrame()
                        && nextIndex > 0 && nextIndex < elements.size()
                        && !future.isDone() && JeiOptRuntimeState.isCurrent(generation)
                        && beforeBatch.getAsBoolean() && !JeiOptClientTickQueue.hasTimeRemaining(1_000_000L)) {
                        return false;
                    }
                    try (var phase = StartupProfile.phase("extract");
                         var batch = new IndexBatchContext(phase);
                         var scope = tooltips == null ? null : tooltips.enter();
                         var capture = jec == null ? null : jec.enter()) {
                        int startIndex = nextIndex;
                        if (schedule != null) {
                            schedule.begin();
                        }
                        while (nextIndex < elements.size()
                            && (shadow == null || shadow.canCapture())
                            && (jec == null || jec.canCapture())
                            && (nextIndex == startIndex || (schedule == null
                                ? JeiOptClientTickQueue.hasTimeRemaining() : schedule.getAsBoolean()))) {
                            if (future.isDone() || !JeiOptRuntimeState.isCurrent(generation)) {
                                future.cancel(false);
                                return true;
                            }
                            int index = nextIndex++;
                            IListElementInfo<?> info = elements.get(index);
                            long started = tooltips == null ? 0L : System.nanoTime();
                            hiddenStateUpdater.update(info.getElement());
                            if (StartupTrace.ENABLED) {
                                StartupTrace.visibility("initial-visibility", index, info.getElement().getTypedIngredient(),
                                    info.getElement().isVisible());
                            }
                            long visible = tooltips == null ? 0L : System.nanoTime();
                            if (shadow == null) {
                                elementAppender.add(search, info);
                            } else {
                                shadow.add(search, info, elementAppender);
                            }
                            if (tooltips != null) {
                                tooltips.added(started, visible);
                            }
                            int completed = index + 1;
                            if (completed % chunkSize == 0 || completed == elements.size()) {
                                JeiOptStartupProgressState.markChunkCompleted(generation);
                            }
                        }
                        if (schedule != null) {
                            schedule.end(nextIndex - startIndex, false);
                        }
                        if (phase != null) {
                            phase.count = nextIndex - startIndex;
                            phase.frameId = JeiOptClientTickQueue.frameId();
                            JeiOptClientTickQueue.processed(phase.count);
                        }
                    }

                    // complete() can synchronously install the filter or invoke listener callbacks.
                    if (nextIndex < elements.size() || JeiOptClientTickQueue.inExtraFrame()) {
                        return false;
                    }
                    if (jec != null && !jec.finish()) {
                        return false;
                    }
                    if (shadow != null && !shadow.finish(search)) {
                        return false;
                    }
                    if (tooltips != null) {
                        tooltips.report();
                    }
                    JeiOptStartupProgressState.markReady(generation);
                    future.complete(search);
                    return true;
                } catch (RuntimeException | LinkageError e) {
                    if (JeiOptClientTickQueue.inExtraFrame()) {
                        JeiOptClientTickQueue.enqueue(generation, future, "index-publish", () -> {
                            future.completeExceptionally(e);
                            return true;
                        });
                        return true;
                    }
                    future.completeExceptionally(e);
                    return true;
                }
            }
        });
        return future;
    }

    /** Snapshot first. Cancelling a future may synchronously register another build. */
    public static void cancelInFlight() {
        List<CompletableFuture<IElementSearch>> pending;
        synchronized (IN_FLIGHT) {
            pending = List.copyOf(IN_FLIGHT.keySet());
        }
        pending.forEach(future -> future.cancel(false));
    }

    private static void updateHiddenState(IListElement<?> element, IIngredientVisibility ingredientVisibility) {
        ITypedIngredient<?> typedIngredient = element.getTypedIngredient();
        boolean visible = ingredientVisibility.isIngredientVisible(typedIngredient);
        if (element.isVisible() != visible) {
            element.setVisible(visible);
        }
    }

    /** Retain the original builder method descriptors for existing callers. */
    @FunctionalInterface
    public interface ElementAppender extends com.tonywww.jeioptimize.core.index.client.ElementAppender {
    }

    @FunctionalInterface
    public interface HiddenStateUpdater {
        void update(IListElement<?> element);
    }

}

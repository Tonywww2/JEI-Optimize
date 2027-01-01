package com.tonywww.jeioptimize.core.publication.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.client.JeiOptStartupDiagnostics;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.index.client.AsyncIngredientFilterBuilder;
import com.tonywww.jeioptimize.core.index.client.TooltipFilterBuild;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.JeiOptStartupProgressState;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.index.client.DeferredNativeSearchStorage;
import com.tonywww.jeioptimize.platform.index.client.DirectSearchStorages;
import com.tonywww.jeioptimize.platform.index.client.JecSearchBuild;
import com.tonywww.jeioptimize.platform.index.client.TooltipSearchAdapter;
import com.tonywww.jeioptimize.platform.runtime.client.ClientContext;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IIngredientVisibility;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.search.ElementPrefixParser;
import mezz.jei.gui.search.IElementSearch;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Coordinates client-thread filter publication across startup and resource reloads. */
public final class JeiOptFilterBootstrap {
    private static final JeiOptFilterBuildGate GATE = new JeiOptFilterBuildGate();
    private static final ThreadLocal<Boolean> GUI_REGISTRATION = new ThreadLocal<>();

    private JeiOptFilterBootstrap() {
    }

    public static void begin(long generation) {
        GATE.begin(generation);
        if (JeiOptRuntimeState.isCurrent(generation)) {
            JeiOptStartupDiagnostics.beginTiming(generation);
        }
    }

    // Compatibility delegates. Timing state belongs to diagnostics.
    public static void cancelTiming(long generation) {
        JeiOptStartupDiagnostics.cancelTiming(generation);
    }

    public static void runtimePublished() {
        JeiOptStartupDiagnostics.runtimePublished();
    }

    public static boolean isTimingStartup() {
        return JeiOptStartupDiagnostics.isTimingStartup();
    }

    public static void clientTickFinished(long tickStarted) {
        JeiOptStartupDiagnostics.clientTickFinished(tickStarted);
    }

    public static long resourceRevision() {
        return ResourceRevision.current();
    }

    public static void resourcesChanged() {
        ResourceRevision.advance();
    }

    public static void runGuiRegistration(Runnable callback) {
        if (Boolean.TRUE.equals(GUI_REGISTRATION.get())) {
            callback.run();
            return;
        }
        GUI_REGISTRATION.set(true);
        try {
            callback.run();
        } finally {
            GUI_REGISTRATION.remove();
        }
    }

    public static boolean canDeferTooltip() {
        return canDeferFilter() && JeiOptFeatureFlags.tooltipSearchIndex()
            && JeiOptCompatibilityState.tooltipPrefix() != 0;
    }

    public static boolean canDeferFilter() {
        return Boolean.TRUE.equals(GUI_REGISTRATION.get()) && ClientContext.isSameThread()
            && JeiOptFeatureFlags.asyncStartup()
            && JeiOptFeatureFlags.budgetedIngredientFilter();
    }

    public static void awaitNewBuilds() {
        if (GATE.hasNewBuilds()) {
            awaitBuilds();
        }
    }

    public static void awaitBuilds() {
        if (JeiOptExecutors.isJeiStartThread()) {
            try (var phase = StartupProfile.phase("await-index")) {
                JeiOptExecutors.awaitJeiStartTask(GATE.completion(JeiOptExecutors.currentJeiStartGeneration()));
            }
        }
    }

    /** The fallback constructs a fresh, fully populated JEI search outside the builder capture. */
    private static void prepareCandidates(IIngredientManager manager) {
        if (!JeiOptCompatibilityState.hasCandidateConsumer() || !ClientContext.isSameThread()
            || !JeiOptFeatureFlags.budgetedPublication() || Boolean.getBoolean("jet.disableSharedItemCandidates")) return;
        try {
            com.tonywww.jeioptimize.platform.compat.candidates.ItemCandidates.preheat(manager,
                JeiOptClientTickQueue::enqueueIndex, JeiOptClientTickQueue::sliceDeadline);
        } catch (RuntimeException | LinkageError unsupported) {
            ModInfo.LOGGER.debug("JET skipped optional runtime candidate preparation", unsupported);
        }
    }

    public static void scheduleNative(Pending pending, AsyncIngredientFilterBuilder.HiddenStateUpdater hiddenState,
        ElementPrefixParser parser, Supplier<IElementSearch> baseline, Consumer<IElementSearch> publish,
        Runnable rebuild, Runnable refresh) {
        if (JeiOptExecutors.isJeiStartThread()) {
            // Some plugins construct a legacy/modern filter outside GUI registration. Capture
            // connection and language on the client, then wait only on the startup thread.
            JeiOptExecutors.runOnMainThreadAndWait(() ->
                scheduleNativeOnClient(pending, hiddenState, parser, baseline, publish, rebuild, refresh));
            awaitBuilds();
        } else {
            scheduleNativeOnClient(pending, hiddenState, parser, baseline, publish, rebuild, refresh);
        }
    }

    private static void scheduleNativeOnClient(Pending pending, AsyncIngredientFilterBuilder.HiddenStateUpdater hiddenState,
        ElementPrefixParser parser, Supplier<IElementSearch> baseline, Consumer<IElementSearch> publish,
        Runnable rebuild, Runnable refresh) {
        FilterPublication publication = new FilterPublication(publish, rebuild, refresh);
        long generation = publication.generation;
        long started = System.nanoTime();
        List<DeferredNativeSearchStorage> storages = pending.storages();
        NativeSealBatch seal = NativeSealBatch.prepare(generation, storages, pending.ingredients().size());
        IIngredientManager manager = pending.ingredientManager();
        prepareCandidates(manager);
        CompletableFuture<IElementSearch> build = AsyncIngredientFilterBuilder.buildBudgetedAsync(pending.ingredients(),
            hiddenState, pending.emptySearch(), (search, info) -> search.add(info, manager),
            JeiOptFeatureFlags.ingredientFilterChunkSize(), generation, parser);
        CompletableFuture<IElementSearch> sealed = build.thenCompose(search -> {
            InitialIngredientOrder.prepare(generation, search);
            if (seal != null) {
                var background = seal.start(search, storages);
                if (background != null) return background;
            }
            return sealNativeStorages(search, storages, generation);
        });
        CompletableFuture<Void> published = sealed.handle((search, failure) -> {
            publication.finish(search, failure, () -> {
                storages.forEach(DeferredNativeSearchStorage::discard);
                // Insertion may have stopped before the last visibility check.
                for (IListElementInfo<?> info : pending.ingredients()) {
                    hiddenState.update(info.getElement());
                }
                return baseline.get();
            });
            ModInfo.LOGGER.info("JEI native budgeted filter published: generation={}, ingredients={}, totalMs={}, retainedBuilders={}, fallback={}",
                generation, pending.ingredients().size(), (System.nanoTime() - started) / 1_000_000L,
                failure == null ? storages.size() : 0, failure != null);
            return null;
        });
        publication.track(build, sealed, published, storages);
    }

    private static CompletableFuture<IElementSearch> sealNativeStorages(IElementSearch search,
        List<DeferredNativeSearchStorage> storages, long generation) {
        return finishStorages(search, storages, generation, DeferredNativeSearchStorage::finish, true);
    }

    /**
     * Budgeted build for JEI builds that construct {@code ElementSearch} directly. Ingredients are added
     * on client ticks, then storage writes share the remaining tick budget before publication.
     * A failed build publishes JEI's synchronous search over the full ingredient list instead.
     */
    public static void scheduleDirect(DirectPending pending, IElementSearch emptySearch,
        AsyncIngredientFilterBuilder.HiddenStateUpdater hiddenState, Consumer<IElementSearch> publish, Runnable rebuild,
        Runnable refresh) {
        FilterPublication publication = new FilterPublication(publish, rebuild, refresh);
        long generation = publication.generation;
        long started = System.nanoTime();
        int total = pending.ingredients().size();
        IIngredientManager manager = pending.ingredientManager();
        prepareCandidates(manager);
        int[] flushedStorages = {0};
        CompletableFuture<IElementSearch> build = AsyncIngredientFilterBuilder.buildBudgetedAsync(pending.ingredients(),
            hiddenState, emptySearch, (search, info) -> search.add(info, manager),
            JeiOptFeatureFlags.ingredientFilterChunkSize(), generation, null,
            DirectSearchStorages.prepare(emptySearch, generation, JeiOptFeatureFlags.ingredientFilterBudgetMs()),
            JecSearchBuild.prepare(emptySearch, generation, total));
        // Read the storages after every ingredient is added; a runtime index rebuild may have replaced one.
        CompletableFuture<IElementSearch> flushed = build.thenCompose(search -> {
            InitialIngredientOrder.prepare(generation, search);
            var storages = DirectSearchStorages.storagesOf(search);
            flushedStorages[0] = storages.size();
            return flushDirectStorages(search, storages, generation);
        });
        CompletableFuture<Void> published = flushed.handle((search, failure) -> {
            publication.finish(search, failure, () -> {
                if (pending.deferVisibility()) {
                    for (IListElementInfo<?> info : pending.ingredients()) {
                        hiddenState.update(info.getElement());
                    }
                }
                return DirectSearchStorages.createSearch(pending.parser(), pending.ingredients(), manager);
            });
            ModInfo.LOGGER.info("JEI direct budgeted filter published: generation={}, ingredients={}, totalMs={}, flushedStorages={}, fallback={}",
                generation, total, (System.nanoTime() - started) / 1_000_000L, failure == null ? flushedStorages[0] : 0, failure != null);
            return null;
        });
        publication.track(build, flushed, published, List.of());
        ModInfo.LOGGER.info("JEI direct budgeted filter scheduled: generation={}, ingredients={}", generation, total);
    }

    private static CompletableFuture<IElementSearch> flushDirectStorages(IElementSearch search, List<DirectSearchStorages.Index> storages,
        long generation) {
        return finishStorages(search, storages, generation, DirectSearchStorages.Index::flush, false);
    }

    private static <S> CompletableFuture<IElementSearch> finishStorages(IElementSearch search,
        List<S> storages, long generation, Consumer<S> finish, boolean nativeBuilders) {
        if (storages.isEmpty()) {
            return CompletableFuture.completedFuture(search);
        }
        CompletableFuture<IElementSearch> result = new CompletableFuture<>();
        JeiOptRuntimeState.track(generation, result);
        BooleanSupplier batch = new BooleanSupplier() {
            private int cursor;
            private int ticks;
            private long totalNanos;
            private long slowestNanos;

            @Override
            public boolean getAsBoolean() {
                ticks++;
                try {
                    // An individual build cannot be interrupted. Limit continuations even on a quiet tick.
                    int maxSteps = nativeBuilders ? 4 : 2;
                    for (int step = 0; step < maxSteps; step++) {
                        if (result.isDone() || !JeiOptRuntimeState.isCurrent(generation)) {
                            result.cancel(false);
                            return true;
                        }
                        long started = System.nanoTime();
                        S storage = storages.get(cursor++);
                        try (var phase = StartupProfile.phase(nativeBuilders ? "seal" : "flush")) {
                            if (phase != null) {
                                if (storage instanceof DirectSearchStorages.Index index) {
                                    index.describe(phase);
                                } else if (storage instanceof DeferredNativeSearchStorage builder) {
                                    phase.detail = "BakedSubstringIndexBuilder";
                                    phase.count = builder.entries();
                                }
                            }
                            finish.accept(storage);
                        }
                        JeiOptClientTickQueue.processed(1);
                        long elapsed = System.nanoTime() - started;
                        totalNanos += elapsed;
                        slowestNanos = Math.max(slowestNanos, elapsed);
                        if (cursor == storages.size()) {
                            if (nativeBuilders) {
                                ModInfo.LOGGER.info("JEI native builders sealed: generation={}, builders={}, sealMs={}, slowestMs={}, ticks={}",
                                    generation, cursor, totalNanos / 1_000_000L, slowestNanos / 1_000_000L, ticks);
                            } else {
                                ModInfo.LOGGER.info("JEI search storages flushed: generation={}, storages={}, flushMs={}, slowestMs={}, ticks={}",
                                    generation, cursor, totalNanos / 1_000_000L, slowestNanos / 1_000_000L, ticks);
                            }
                            result.complete(search);
                            return true;
                        }
                        if (nativeBuilders) {
                            long reserve = nativeReserve(storages.get(cursor), storage, elapsed);
                            if (reserve == Long.MAX_VALUE || !JeiOptClientTickQueue.hasTimeRemaining(reserve)) {
                                break;
                            }
                        } else if (elapsed >= 1_000_000L || !JeiOptClientTickQueue.hasTimeRemaining(1_000_000L)) {
                            break;
                        }
                    }
                    return false;
                } catch (RuntimeException | LinkageError failure) {
                    // The publication completion handler owns cleanup of all native builders.
                    result.completeExceptionally(failure);
                    return true;
                }
            }
        };
        long reserve = nativeBuilders ? nativeReserve(storages.get(0), null, 0L) : Long.MAX_VALUE;
        if (reserve != Long.MAX_VALUE) {
            JeiOptClientTickQueue.continueOrEnqueue(generation, result, batch, reserve);
        } else {
            JeiOptClientTickQueue.enqueue(generation, result, "seal", batch);
        }
        return result;
    }

    private static long nativeReserve(Object next, Object previous, long elapsed) {
        if (!(next instanceof DeferredNativeSearchStorage builder) || builder.entries() > 8_192) {
            return Long.MAX_VALUE;
        }
        // Build cost follows accepted strings, not ingredient count. Estimate from a non-trivial
        // previous builder and retain a safety margin for the rest of the client tick.
        long perKey = 800L;
        if (previous instanceof DeferredNativeSearchStorage prior && prior.entries() >= 1_024) {
            perKey = Math.max(perKey, elapsed / prior.entries());
        }
        return 1_500_000L + Math.max(1_000_000L, builder.entries() * perKey);
    }

    /** Each callback may synchronously stop JEI or start a reload. Recheck before touching the next owner. */
    static void installFilter(Runnable checkActive, Runnable install, BooleanSupplier needsRebuild,
        Runnable rebuild, Runnable refresh) {
        checkActive.run();
        install.run();
        checkActive.run();
        if (needsRebuild.getAsBoolean()) {
            try (var phase = StartupProfile.phase("rebuild")) {
                rebuild.run();
            }
            checkActive.run();
        }
        try (var phase = StartupProfile.phase("filter-refresh")) {
            refresh.run();
        }
        checkActive.run();
    }

    private static final class FilterPublication {
        private final long generation = JeiOptRuntimeState.currentGeneration();
        private final long initialResources = resourceRevision();
        private final String initialLanguage = ClientContext.language();
        // Changing dimensions can replace the level without changing JEI's connection.
        private final Object initialConnection = ClientContext.connection();
        private final Consumer<IElementSearch> publish;
        private final Runnable rebuild;
        private final Runnable refresh;

        private FilterPublication(Consumer<IElementSearch> publish, Runnable rebuild, Runnable refresh) {
            this.publish = publish;
            this.rebuild = rebuild;
            this.refresh = refresh;
        }

        private void checkActive() {
            if (!ClientContext.isSameThread()) {
                throw new IllegalStateException("Filter publication requires client thread");
            }
            JeiOptExecutors.checkJeiStartGeneration(generation);
            if (ClientContext.connection() != initialConnection) {
                throw new CancellationException("Connection changed during filter build");
            }
        }

        private void finish(IElementSearch search, Throwable failure, Supplier<IElementSearch> baseline) {
            Throwable cause = recoverableFailure(failure);
            if (cause != null) {
                checkActive();
                ModInfo.LOGGER.warn("JEI budgeted filter build failed. Retrying once with JEI's synchronous search.", cause);
                search = baseline.get();
            }
            install(search, false);
        }

        private void install(IElementSearch search, boolean forceRebuild) {
            // A fresh search alone does not restore the element info cache after a partial reload.
            installFilter(this::checkActive, () -> publish.accept(search),
                () -> forceRebuild || initialResources != resourceRevision()
                    || !initialLanguage.equals(ClientContext.language()),
                rebuild, refresh);
        }

        private void track(CompletableFuture<?> build, CompletableFuture<?> finalized, CompletableFuture<Void> published,
            List<DeferredNativeSearchStorage> storages) {
            JeiOptStartupProgressState.trackPublication(generation, published);
            published.whenComplete((ignored, failure) -> {
                if (failure != null) {
                    build.cancel(false);
                    if (finalized != build) {
                        finalized.cancel(false);
                    }
                    if (!storages.isEmpty()) {
                        ClientContext.execute(() -> storages.forEach(DeferredNativeSearchStorage::discard));
                    }
                }
            });
            GATE.register(generation, published);
            JeiOptRuntimeState.track(generation, published);
        }
    }

    static Throwable recoverableFailure(Throwable failure) {
        Throwable cause = failure;
        while (cause instanceof CompletionException && cause.getCause() != null) {
            cause = cause.getCause();
        }
        if (cause instanceof CancellationException cancelled) {
            throw cancelled;
        }
        if (cause instanceof Error error && !(error instanceof LinkageError)) {
            throw error;
        }
        return cause;
    }

    public static void scheduleTooltip(List<? extends IListElementInfo<?>> infos, IIngredientManager manager,
        IIngredientVisibility visibility, ElementPrefixParser parser, IElementSearch empty,
        Supplier<IElementSearch> factory, Supplier<IElementSearch> baseline, Consumer<IElementSearch> publish,
        Runnable rebuild, Runnable refresh) {
        scheduleTooltip(infos, manager, AsyncIngredientFilterBuilder.visibilityRule(visibility), parser, empty, factory,
            baseline, publish, rebuild, refresh);
    }

    public static void scheduleTooltip(List<? extends IListElementInfo<?>> infos, IIngredientManager manager,
        AsyncIngredientFilterBuilder.HiddenStateUpdater hiddenState, ElementPrefixParser parser, IElementSearch empty,
        Supplier<IElementSearch> factory, Supplier<IElementSearch> baseline, Consumer<IElementSearch> publish,
        Runnable rebuild, Runnable refresh) {
        FilterPublication publication = new FilterPublication(publish, rebuild, refresh);
        long generation = publication.generation;
        prepareCandidates(manager);
        TooltipFilterBuild tooltipBuild;
        CompletableFuture<IElementSearch> build;
        try {
            TooltipSearchAdapter adapter = new TooltipSearchAdapter(parser, empty);
            if (adapter.mode().equals("DISABLED")) {
                throw new IllegalStateException("Tooltip search disabled");
            }
            tooltipBuild = new TooltipFilterBuild(infos, manager, hiddenState, parser, empty, factory, adapter);
            build = tooltipBuild.start();
        } catch (Exception | LinkageError failure) {
            ModInfo.LOGGER.info("JEI tooltip index bypass: {}; retaining native search", failure.getMessage());
            recoverableFailure(failure);
            publication.checkActive();
            publication.install(baseline.get(), false);
            return;
        } catch (Throwable failure) {
            if (failure instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException(failure);
        }
        CompletableFuture<Void> published = build.thenAccept(search -> {
            InitialIngredientOrder.prepare(generation, search);
            publication.install(search, tooltipBuild.needsRebuildBeforePublication());
            JeiOptStartupProgressState.markReady(generation);
            ModInfo.LOGGER.info("JEI tooltip filter published on client thread: generation={}", generation);
        });
        publication.track(build, build, published, List.of());
    }

    public static void clear() {
        JeiOptStartupDiagnostics.clearTiming();
        GATE.clear();
    }

    public record Pending(
        List<IListElementInfo<?>> ingredients,
        IIngredientManager ingredientManager,
        IElementSearch emptySearch,
        List<DeferredNativeSearchStorage> storages
    ) {
    }

    /** State handed from the deferred {@code ElementSearch} construction to the filter's RETURN callback. */
    public record DirectPending(
        List<IListElementInfo<?>> ingredients,
        IIngredientManager ingredientManager,
        ElementPrefixParser parser,
        boolean deferVisibility
    ) {
    }
}

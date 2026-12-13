package com.tonywww.jeioptimize.runtime;

import com.tonywww.jeioptimize.JeiOptimize;
import com.tonywww.jeioptimize.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.index.AsyncIngredientFilterBuilder;
import com.tonywww.jeioptimize.index.DeferredNativeSearchStorage;
import com.tonywww.jeioptimize.index.DirectSearchStorages;
import com.tonywww.jeioptimize.index.TooltipFilterBuild;
import com.tonywww.jeioptimize.index.TooltipSearchAdapter;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IIngredientVisibility;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.search.ElementPrefixParser;
import mezz.jei.gui.search.IElementSearch;
import net.minecraft.client.Minecraft;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Coordinates deferred filter publication, resource reloads and startup timing. */
public final class JeiOptFilterBootstrap {
    private static final JeiOptFilterBuildGate GATE = new JeiOptFilterBuildGate();
    private static final ThreadLocal<Boolean> GUI_REGISTRATION = new ThreadLocal<>();
    private static volatile StartupTiming startupTiming;
    private static final java.util.concurrent.atomic.AtomicLong RESOURCE_REVISION = new java.util.concurrent.atomic.AtomicLong();

    private JeiOptFilterBootstrap() {
    }

    public static void begin(long generation) {
        GATE.begin(generation);
        startupTiming = new StartupTiming(generation);
    }

    public static void cancelTiming(long generation) {
        StartupTiming timing = startupTiming;
        if (timing != null && timing.generation == generation) {
            timing.cancelled = true;
        }
    }

    public static void runtimePublished() {
        StartupTiming timing = startupTiming;
        if (timing != null && JeiOptRuntimeState.isCurrent(timing.generation)) {
            timing.published = true;
            JeiOptimize.LOGGER.info(
                "JEI startup runtime timing: generation={}, runtimePublishedAtEpochMs={}, startupToRuntimePublishedMs={}, sidebarInteractive=notMeasured",
                timing.generation, System.currentTimeMillis(), (System.nanoTime() - timing.started) / 1_000_000L);
        }
    }

    public static boolean isTimingStartup() {
        return startupTiming != null;
    }

    public static void clientTickFinished(long tickStarted) {
        StartupTiming timing = startupTiming;
        if (timing == null || tickStarted <= 0) {
            return;
        }
        if (timing.cancelled) {
            startupTiming = null;
            return;
        }
        long elapsed = System.nanoTime() - tickStarted;
        timing.ticks++;
        timing.totalTickNanos += elapsed;
        timing.maxTickNanos = Math.max(timing.maxTickNanos, elapsed);
        if (timing.published) {
            JeiOptimize.LOGGER.info(
                "JEI startup client tick timing: generation={}, fullClientTicks={}, totalClientTickMs={}, maxClientTickMs={}",
                timing.generation, timing.ticks, timing.totalTickNanos / 1_000_000L, timing.maxTickNanos / 1_000_000L);
            startupTiming = null;
        }
    }

    public static long resourceRevision() {
        return RESOURCE_REVISION.get();
    }

    public static void resourcesChanged() {
        RESOURCE_REVISION.incrementAndGet();
    }

    public static void runGuiRegistration(Runnable callback) {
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
        return Boolean.TRUE.equals(GUI_REGISTRATION.get()) && Minecraft.getInstance().isSameThread()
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
            JeiOptExecutors.awaitJeiStartTask(GATE.completion(JeiOptExecutors.currentJeiStartGeneration()));
        }
    }

    /** The fallback constructs a fresh, fully populated JEI search outside the builder capture. */
    public static void scheduleNative(Pending pending, AsyncIngredientFilterBuilder.HiddenStateUpdater hiddenState,
        ElementPrefixParser parser, Supplier<IElementSearch> baseline, Consumer<IElementSearch> publish,
        Runnable rebuild, Runnable refresh) {
        FilterPublication publication = new FilterPublication(publish, rebuild, refresh);
        long generation = publication.generation;
        long started = System.nanoTime();
        List<DeferredNativeSearchStorage> storages = pending.storages();
        IIngredientManager manager = pending.ingredientManager();
        CompletableFuture<IElementSearch> build = AsyncIngredientFilterBuilder.buildBudgetedAsync(pending.ingredients(),
            hiddenState, pending.emptySearch(), (search, info) -> search.add(info, manager),
            JeiOptFeatureFlags.ingredientFilterChunkSize(), generation, parser);
        CompletableFuture<IElementSearch> sealed = build.thenCompose(search -> sealNativeStorages(search, storages, generation));
        CompletableFuture<Void> published = sealed.handle((search, failure) -> {
            publication.finish(search, failure, () -> {
                storages.forEach(DeferredNativeSearchStorage::discard);
                // Insertion may have stopped before the last visibility check.
                for (IListElementInfo<?> info : pending.ingredients()) {
                    hiddenState.update(info.getElement());
                }
                return baseline.get();
            });
            JeiOptimize.LOGGER.info("JEI native budgeted filter published: generation={}, ingredients={}, totalMs={}, retainedBuilders={}, fallback={}",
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
        int[] flushedStorages = {0};
        CompletableFuture<IElementSearch> build = AsyncIngredientFilterBuilder.buildBudgetedAsync(pending.ingredients(),
            hiddenState, emptySearch, (search, info) -> search.add(info, manager),
            JeiOptFeatureFlags.ingredientFilterChunkSize(), generation, null);
        // Read the storages after every ingredient is added; a runtime index rebuild may have replaced one.
        CompletableFuture<IElementSearch> flushed = build.thenCompose(search -> {
            List<Object> storages = DirectSearchStorages.storagesOf(search);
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
            JeiOptimize.LOGGER.info("JEI direct budgeted filter published: generation={}, ingredients={}, totalMs={}, flushedStorages={}, fallback={}",
                generation, total, (System.nanoTime() - started) / 1_000_000L, failure == null ? flushedStorages[0] : 0, failure != null);
            return null;
        });
        publication.track(build, flushed, published, List.of());
        JeiOptimize.LOGGER.info("JEI direct budgeted filter scheduled: generation={}, ingredients={}", generation, total);
    }

    private static CompletableFuture<IElementSearch> flushDirectStorages(IElementSearch search, List<Object> storages,
        long generation) {
        return finishStorages(search, storages, generation, DirectSearchStorages::flush, false);
    }

    private static <S> CompletableFuture<IElementSearch> finishStorages(IElementSearch search,
        List<S> storages, long generation, Consumer<S> finish, boolean nativeBuilders) {
        if (storages.isEmpty()) {
            return CompletableFuture.completedFuture(search);
        }
        CompletableFuture<IElementSearch> result = new CompletableFuture<>();
        JeiOptRuntimeState.track(generation, result);
        JeiOptClientTickQueue.enqueue(new BooleanSupplier() {
            private int cursor;
            private int ticks;
            private long totalNanos;
            private long slowestNanos;

            @Override
            public boolean getAsBoolean() {
                ticks++;
                try {
                    // A single storage write cannot be interrupted. Only pair it with a second
                    // one after a cheap first write and with at least a millisecond still free.
                    for (int step = 0; step < 2; step++) {
                        if (result.isDone() || !JeiOptRuntimeState.isCurrent(generation)) {
                            result.cancel(false);
                            return true;
                        }
                        long started = System.nanoTime();
                        finish.accept(storages.get(cursor++));
                        long elapsed = System.nanoTime() - started;
                        totalNanos += elapsed;
                        slowestNanos = Math.max(slowestNanos, elapsed);
                        if (cursor == storages.size()) {
                            if (nativeBuilders) {
                                JeiOptimize.LOGGER.info("JEI native builders sealed: generation={}, builders={}, sealMs={}, slowestMs={}, ticks={}",
                                    generation, cursor, totalNanos / 1_000_000L, slowestNanos / 1_000_000L, ticks);
                            } else {
                                JeiOptimize.LOGGER.info("JEI search storages flushed: generation={}, storages={}, flushMs={}, slowestMs={}, ticks={}",
                                    generation, cursor, totalNanos / 1_000_000L, slowestNanos / 1_000_000L, ticks);
                            }
                            result.complete(search);
                            return true;
                        }
                        if (elapsed >= 1_000_000L || !JeiOptClientTickQueue.hasTimeRemaining(1_000_000L)) {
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
        });
        return result;
    }

    private static final class FilterPublication {
        private final long generation = JeiOptRuntimeState.currentGeneration();
        private final long initialResources = resourceRevision();
        private final String initialLanguage = Minecraft.getInstance().getLanguageManager().getSelected();
        // Changing dimensions can replace the level without changing JEI's connection.
        private final Object initialConnection = Minecraft.getInstance().getConnection();
        private final Consumer<IElementSearch> publish;
        private final Runnable rebuild;
        private final Runnable refresh;

        private FilterPublication(Consumer<IElementSearch> publish, Runnable rebuild, Runnable refresh) {
            this.publish = publish;
            this.rebuild = rebuild;
            this.refresh = refresh;
        }

        private void checkActive() {
            if (!Minecraft.getInstance().isSameThread()) {
                throw new IllegalStateException("Filter publication requires client thread");
            }
            JeiOptExecutors.checkJeiStartGeneration(generation);
            if (Minecraft.getInstance().getConnection() != initialConnection) {
                throw new CancellationException("Connection changed during filter build");
            }
        }

        private void finish(IElementSearch search, Throwable failure, Supplier<IElementSearch> baseline) {
            Throwable cause = recoverableFailure(failure);
            checkActive();
            if (cause != null) {
                JeiOptimize.LOGGER.warn("JEI budgeted filter build failed. Retrying once with JEI's synchronous search.", cause);
                search = baseline.get();
                checkActive();
            }
            publish.accept(search);
            // A fresh search alone does not restore the element info cache after a partial reload.
            if (initialResources != resourceRevision()
                || !initialLanguage.equals(Minecraft.getInstance().getLanguageManager().getSelected())) {
                rebuild.run();
            }
            refresh.run();
        }

        private void track(CompletableFuture<?> build, CompletableFuture<?> finalized, CompletableFuture<Void> published,
            List<DeferredNativeSearchStorage> storages) {
            JeiOptStartupProgressState.trackPublication(generation, published);
            published.whenComplete((ignored, failure) -> {
                if (failure != null) {
                    build.cancel(false);
                    finalized.cancel(false);
                    if (!storages.isEmpty()) {
                        Minecraft.getInstance().execute(() -> storages.forEach(DeferredNativeSearchStorage::discard));
                    }
                }
            });
            GATE.register(generation, published);
            JeiOptRuntimeState.track(generation, build);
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
        long generation = JeiOptRuntimeState.currentGeneration();
        long initialResources = resourceRevision();
        String initialLanguage = Minecraft.getInstance().getLanguageManager().getSelected();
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
            JeiOptimize.LOGGER.info("JEI tooltip index bypass: {}; retaining native search", failure.getMessage());
            publish.accept(baseline.get());
            refresh.run();
            return;
        } catch (Throwable failure) {
            if (failure instanceof Error error) {
                throw error;
            }
            throw new IllegalStateException(failure);
        }
        CompletableFuture<Void> published = build.thenAccept(search -> {
            if (!Minecraft.getInstance().isSameThread()) {
                throw new IllegalStateException("Filter publication requires client thread");
            }
            JeiOptExecutors.checkJeiStartGeneration(generation);
            publish.accept(search);
            if (tooltipBuild.needsRebuildBeforePublication() || initialResources != resourceRevision()
                || !initialLanguage.equals(Minecraft.getInstance().getLanguageManager().getSelected())) {
                rebuild.run();
            }
            refresh.run();
            JeiOptStartupProgressState.markReady(generation);
            JeiOptimize.LOGGER.info("JEI tooltip filter published on client thread: generation={}", generation);
        });
        JeiOptStartupProgressState.trackPublication(generation, published);
        GATE.register(generation, published);
        JeiOptRuntimeState.track(generation, published);
    }

    public static void clear() {
        startupTiming = null;
        GATE.clear();
    }

    private static final class StartupTiming {
        private final long generation;
        private final long started = System.nanoTime();
        private long ticks;
        private long totalTickNanos;
        private long maxTickNanos;
        private volatile boolean published;
        private volatile boolean cancelled;

        private StartupTiming(long generation) {
            this.generation = generation;
        }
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

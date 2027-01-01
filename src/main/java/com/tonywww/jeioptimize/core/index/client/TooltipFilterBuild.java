package com.tonywww.jeioptimize.core.index.client;

import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.platform.index.client.TooltipUseProfile;
import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.index.TooltipIndexPipeline;
import com.tonywww.jeioptimize.core.index.TooltipSnapshotProducer;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.JeiOptStartupProgressState;
import com.tonywww.jeioptimize.core.runtime.JeiOptTooltipCache;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import com.tonywww.jeioptimize.core.runtime.TooltipCaptureContext;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.core.snapshot.TooltipSearchSnapshot;
import com.tonywww.jeioptimize.platform.index.client.TooltipAwareElementSearch;
import com.tonywww.jeioptimize.platform.index.client.TooltipSearchAdapter;
import com.tonywww.jeioptimize.platform.index.client.TooltipSearchBackend;
import com.tonywww.jeioptimize.platform.runtime.client.ClientContext;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IIngredientVisibility;
import mezz.jei.gui.ingredients.IListElement;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.search.ElementPrefixParser;
import mezz.jei.gui.search.IElementSearch;

import java.util.ArrayList;
import java.util.List;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import java.util.function.BooleanSupplier;

public final class TooltipFilterBuild {
    private static final Set<TooltipFilterBuild> ACTIVE = Collections.newSetFromMap(new IdentityHashMap<>());
    private final long generation = JeiOptRuntimeState.currentGeneration();
    private List<? extends IListElementInfo<?>> infos;
    private List<IListElement<?>> elements;
    private IIngredientManager manager;
    private AsyncIngredientFilterBuilder.HiddenStateUpdater hiddenState;
    private ElementPrefixParser parser;
    private Supplier<IElementSearch> nativeFactory;
    private TooltipSearchAdapter adapter;
    private String mode;
    private Object connection = ClientContext.connection();
    private Object level = ClientContext.level();
    private Object player = ClientContext.player();
    private String language = ClientContext.language();
    private long resourceRevision = ResourceRevision.current();
    private final JeiOptTooltipCache cache;
    private final AtomicBoolean cancelled = new AtomicBoolean();
    private final CompletableFuture<IElementSearch> completion = new CompletableFuture<>();
    private final List<String> tokens = new ArrayList<>(List.of("", "attack", "\u0000absent\u0000", " "));
    private TooltipSearchBackend backend;
    private IElementSearch nativeSearch;
    private IElementSearch reference;
    private TooltipAwareElementSearch candidate;
    private TooltipIndexPipeline pipeline;
    private TooltipSnapshotProducer producer;
    private final AdaptiveIndexSchedule schedule =
        JeiOptFeatureFlags.adaptiveScheduling() ? new AdaptiveIndexSchedule() : null;
    private int referenceCursor;
    private int queryCursor;
    private int extracted;
    private int ticks;
    private long extractionNanos;
    private long maxCallbackNanos;
    private long maxTickNanos;
    private long stepStarted;
    private long referenceAddNanos;
    private long getterNanos;
    private long maxGetterNanos;
    private int getterCalls;
    private int backpressureYields;
    private int waitingTicks;
    private int maxElementsPerTick;
    private boolean rebuildBeforePublication;
    private boolean referenceStarted;
    private boolean fallback;
    private boolean validating;
    private int tooltipSettings = -1;
    private BooleanSupplier advancedSetting;
    private final long started = System.nanoTime();
    private final TooltipUseProfile observations = StartupProfile.active() ? new TooltipUseProfile() : null;

    public TooltipFilterBuild(List<? extends IListElementInfo<?>> infos, IIngredientManager manager,
        IIngredientVisibility visibility, ElementPrefixParser parser, IElementSearch nativeSearch,
        Supplier<IElementSearch> nativeFactory, TooltipSearchAdapter adapter) throws ReflectiveOperationException {
        this(infos, manager, AsyncIngredientFilterBuilder.visibilityRule(visibility), parser, nativeSearch, nativeFactory, adapter);
    }

    /** Applies the filter's own hidden-state rule, which may also hide whole ingredient types. */
    public TooltipFilterBuild(List<? extends IListElementInfo<?>> infos, IIngredientManager manager,
        AsyncIngredientFilterBuilder.HiddenStateUpdater hiddenState, ElementPrefixParser parser, IElementSearch nativeSearch,
        Supplier<IElementSearch> nativeFactory, TooltipSearchAdapter adapter) throws ReflectiveOperationException {
        this.infos = List.copyOf(infos);
        this.elements = infos.stream().map(IListElementInfo::getElement).<IListElement<?>>map(element -> element).toList();
        this.manager = manager;
        this.hiddenState = hiddenState;
        this.parser = parser;
        this.nativeSearch = nativeSearch;
        this.nativeFactory = nativeFactory;
        this.adapter = adapter;
        this.mode = adapter.mode();
        this.backend = new TooltipSearchBackend(adapter.modern());
        this.cache = new JeiOptTooltipCache(JeiOptFeatureFlags.tooltipStringCache() ? 16L * 1024 * 1024 : 0);
    }

    public CompletableFuture<IElementSearch> start() {
        JeiOptExecutors.configureWorkerThreads(JeiOptFeatureFlags.workerThreads());
        TooltipSearchBackend target = backend;
        pipeline = new TooltipIndexPipeline(JeiOptExecutors.workerExecutor(), 2, 3L * 1024 * 1024,
            adapter.modern(), target::put);
        producer = new TooltipSnapshotProducer(pipeline, infos.size());
        synchronized (ACTIVE) {
            ACTIVE.add(this);
        }
        completion.whenComplete((result, failure) -> {
            if (failure != null) {
                cancelled.set(true);
                pipeline.cancel();
                ClientContext.execute(this::release);
            }
        });
        JeiOptRuntimeState.track(generation, completion);
        JeiOptStartupProgressState.registerBuild(generation, infos.size(), infos.size());
        JeiOptClientTickQueue.enqueueIndex(generation, completion, "tooltip", this::step);
        return completion;
    }

    private boolean step() {
        if (cancelled.get() || !JeiOptRuntimeState.isCurrent(generation)) {
            cancel();
            return true;
        }
        long tickStart = System.nanoTime();
        stepStarted = tickStart;
        ticks++;
        try {
            if (!ClientContext.isSameThread()) {
                throw new IllegalStateException("Tooltip extraction requires client thread");
            }
            if (ClientContext.connection() != connection) {
                cancel();
                return true;
            }
            if (!fallback && pipeline.failure() != null) {
                beginFallback(pipeline.failure());
            }
            if (updateContext()) {
                cache.clear();
                if (!fallback) {
                    ModInfo.LOGGER.info("JEI tooltip indexing fell back to native search for generation {} "
                        + "after resources or tooltip context changed", generation);
                    switchToNative();
                } else if (referenceStarted) {
                    // Finish collecting every element. JEI will rebuild once with the final
                    // settings before the sidebar is published, even after repeated reloads.
                    rebuildBeforePublication = true;
                }
            }
            if (JeiOptClientTickQueue.inExtraFrame() && (fallback || validating || producer.finished())) {
                return false;
            }
            if (fallback) {
                if (!pipeline.completion().isDone()) {
                    waitingTicks++;
                    return false;
                }
                if (!referenceStarted) {
                    reference = nativeFactory.get();
                    referenceStarted = true;
                }
                return buildReference(true);
            }
            if (validating) {
                return buildReference(false);
            }
            TooltipSnapshotProducer.Step progress;
            try (var phase = StartupProfile.phase("extract");
                 var observed = observations == null ? null : observations.enter()) {
                if (schedule == null) {
                    progress = producer.pump(JeiOptClientTickQueue::hasTimeRemaining, this::extract);
                } else {
                    schedule.begin();
                    progress = producer.pump(schedule, this::extract, schedule.writerBatchSize());
                    schedule.end(progress.processed(), progress.backpressured());
                }
                if (phase != null) {
                    phase.count = progress.processed();
                    phase.frameId = JeiOptClientTickQueue.frameId();
                    phase.detail = progress.backpressured() ? "tooltip-backpressure" : "tooltip";
                }
            }
            JeiOptClientTickQueue.processed(progress.processed());
            maxElementsPerTick = Math.max(maxElementsPerTick, progress.processed());
            if (progress.backpressured()) {
                backpressureYields++;
            }
            if (!producer.finished() || !pipeline.completion().isDone()) {
                if (progress.processed() == 0) {
                    waitingTicks++;
                }
                return false;
            }
            if (JeiOptClientTickQueue.inExtraFrame()) {
                return false;
            }
            pipeline.completion().join();
            backend.freeze();
            if (JeiOptFeatureFlags.tooltipSearchMetrics()) {
                validating = true;
                reference = nativeFactory.get();
                return false;
            }
            complete(new TooltipAwareElementSearch(nativeSearch, adapter, elements, backend));
            return true;
        } catch (RuntimeException | LinkageError failure) {
            if (fallback) {
                completion.completeExceptionally(failure);
                release();
                return true;
            }
            try {
                beginFallback(failure);
            } catch (RuntimeException | LinkageError fallbackFailure) {
                completion.completeExceptionally(fallbackFailure);
                release();
                return true;
            }
            return false;
        } finally {
            maxTickNanos = Math.max(maxTickNanos, System.nanoTime() - tickStart);
        }
    }

    private TooltipSearchSnapshot extract(int ordinal) {
        if (cancelled.get() || !JeiOptRuntimeState.isCurrent(generation)) {
            throw new java.util.concurrent.CancellationException();
        }
        IListElementInfo<?> info = infos.get(ordinal);
        long before = observations == null ? 0 : System.nanoTime();
        hiddenState.update(info.getElement());
        long visible = observations == null ? 0 : System.nanoTime();
        if (StartupTrace.ENABLED) {
            StartupTrace.visibility("initial-visibility", ordinal, info.getElement().getTypedIngredient(), info.getElement().isVisible());
        }
        TooltipCaptureContext capture = TooltipCaptureContext.suppress(info, ordinal);
        addMeasured(nativeSearch, info, capture, false);
        if (observations != null) observations.added(before, visible);
        if (capture.failed() || capture.snapshot() == null) {
            throw new IllegalStateException("Incomplete tooltip capture");
        }
        if (tooltipSettings != -1 && tooltipSettings != capture.settings()) {
            cache.clear();
            throw new IllegalStateException("Tooltip settings changed during build");
        }
        tooltipSettings = capture.settings();
        advancedSetting = capture.advancedSetting();
        TooltipSearchSnapshot snapshot = capture.snapshot();
        extracted++;
        cache.put(ordinal, snapshot.tooltipStrings());
        if (JeiOptFeatureFlags.tooltipSearchMetrics()) {
            for (String text : snapshot.tooltipStrings()) {
                if (tokens.size() < 64 && !text.isEmpty()) {
                    tokens.add(text);
                    tokens.add(text.substring(0, Math.min(2, text.length())));
                }
            }
        }
        JeiOptStartupProgressState.markChunkCompleted(generation);
        return snapshot;
    }

    private void addMeasured(IElementSearch search, IListElementInfo<?> info, TooltipCaptureContext capture,
        boolean referenceBuild) {
        try (capture) {
            long before = System.nanoTime();
            try {
                search.add(info, manager);
            } finally {
                long elapsed = System.nanoTime() - before;
                extractionNanos += elapsed;
                maxCallbackNanos = Math.max(maxCallbackNanos, elapsed);
                if (referenceBuild) {
                    referenceAddNanos += elapsed;
                }
            }
        } finally {
            getterNanos += capture.getterNanos();
            maxGetterNanos = Math.max(maxGetterNanos, capture.maxGetterNanos());
            getterCalls += capture.getterCalls();
        }
    }

    private boolean buildReference(boolean fallbackBuild) {
        boolean processed = false;
        while (referenceCursor < infos.size() && (!processed || JeiOptClientTickQueue.hasTimeRemaining())) {
            if (cancelled.get() || !JeiOptRuntimeState.isCurrent(generation)) {
                cancel();
                return true;
            }
            IListElementInfo<?> info = infos.get(referenceCursor);
            hiddenState.update(info.getElement());
            addMeasured(reference, info, TooltipCaptureContext.replay(info, referenceCursor, cache.get(referenceCursor)), true);
            referenceCursor++;
            JeiOptClientTickQueue.processed(1);
            processed = true;
        }
        if (referenceCursor < infos.size()) {
            return false;
        }
        if (fallbackBuild) {
            complete(reference);
            return true;
        }
        if (candidate == null) {
            candidate = new TooltipAwareElementSearch(nativeSearch, adapter, elements, backend);
        }
        String token = tokens.get(queryCursor);
        for (String query : List.of(token, com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState.tooltipPrefix() + token)) {
            ElementPrefixParser.TokenInfo parsed = parser.parseToken(query).orElse(null);
            if (parsed != null) {
                var expected = reference.getSearchResults(parsed);
                var actual = candidate.getSearchResults(parsed);
                if (actual.size() != expected.size() || !actual.containsAll(expected)) {
                    throw new IllegalStateException("Tooltip query differs at sample " + queryCursor);
                }
            }
        }
        queryCursor++;
        if (queryCursor < tokens.size()) {
            return false;
        }
        validateRuntimeAddition();
        ModInfo.LOGGER.info("JEI tooltip optimized validation passed: {} queries, {} ingredients", queryCursor * 2, infos.size());
        complete(candidate);
        return true;
    }

    private void validateRuntimeAddition() {
        if (infos.isEmpty()) {
            return;
        }
        try {
            IElementSearch addedOnly = nativeFactory.get();
            TooltipSearchBackend empty = new TooltipSearchBackend(adapter.modern());
            empty.freeze();
            TooltipAwareElementSearch addedWrapper = new TooltipAwareElementSearch(addedOnly, adapter,
                List.of(), empty);
            IListElementInfo<?> info = infos.get(0);
            addMeasured(addedWrapper, info, TooltipCaptureContext.replay(info, 0, cache.get(0)), true);
            if (!addedWrapper.getAllIngredients().contains(info.getElement())) {
                throw new IllegalStateException("Runtime addition missing");
            }
            for (String text : tokens) {
                var token = parser.parseToken(com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState.tooltipPrefix() + text);
                if (token.isPresent() && !addedWrapper.getSearchResults(token.get()).equals(addedOnly.getSearchResults(token.get()))) {
                    throw new IllegalStateException("Runtime addition tooltip mismatch");
                }
            }
            ModInfo.LOGGER.info("JEI tooltip runtime-add validation passed on isolated delegate");
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException(failure);
        }
    }

    private boolean updateContext() {
        String selected = ClientContext.language();
        long revision = ResourceRevision.current();
        String currentMode = adapter.mode();
        int settings = advancedSetting == null ? tooltipSettings : (advancedSetting.getAsBoolean() ? 1 : 0);
        if (revision == resourceRevision && language.equals(selected) && ClientContext.level() == level
            && ClientContext.player() == player && mode.equals(currentMode) && settings == tooltipSettings) {
            return false;
        }
        resourceRevision = revision;
        language = selected;
        level = ClientContext.level();
        player = ClientContext.player();
        mode = currentMode;
        tooltipSettings = settings;
        return true;
    }

    public boolean needsRebuildBeforePublication() {
        return rebuildBeforePublication;
    }

    private void beginFallback(Throwable failure) {
        ModInfo.LOGGER.warn("JEI tooltip indexing fell back to native search for generation {}", generation, failure);
        switchToNative();
    }

    private void switchToNative() {
        fallback = true;
        validating = false;
        pipeline.cancel();
        producer.clear();
        backend = null;
        nativeSearch = null;
        candidate = null;
        reference = null;
        referenceStarted = false;
        referenceCursor = 0;
    }

    private void complete(IElementSearch search) {
        if (cancelled.get() || !JeiOptRuntimeState.isCurrent(generation)) {
            cancel();
            return;
        }
        if (observations != null) observations.report();
        TooltipIndexPipeline.Metrics metrics = pipeline.metrics();
        int ingredientCount = infos.size();
        long cacheHits = cache.hits();
        long cacheBytes = cache.weight();
        long peakCharacters = Math.max(producer.peakCharacters(), metrics.peakCharacters());
        long peakBytes = Math.max(producer.peakBytes(), metrics.peakBytes());
        String sharing = backend == null ? "" : backend.sharing();
        release();
        completion.complete(search);
        maxTickNanos = Math.max(maxTickNanos, System.nanoTime() - stepStarted);
        ModInfo.LOGGER.info(
            "JEI tooltip index ready: generation={}, ingredients={}, extracted={}, ticks={}, nativeFallback={}, cacheHits={}, cacheBytes={}, clientAddMs={}, maxElementMs={}, maxBuildStepMs={}, totalMs={}, getterCalls={}, getterMs={}, maxGetterMs={}, workerMs={}, batches={}, consumedBatches={}, peakQueuedBatches={}, peakPendingChars={}, peakPendingBytes={}, queueFullYields={}, waitingTicks={}, maxElementsPerTick={}, referenceAddMs={}{}",
            generation, ingredientCount, extracted, ticks, fallback, cacheHits, cacheBytes,
            extractionNanos / 1_000_000L, maxCallbackNanos / 1_000_000L, maxTickNanos / 1_000_000L,
            (System.nanoTime() - started) / 1_000_000L,
            getterCalls, getterNanos / 1_000_000L, maxGetterNanos / 1_000_000L,
            metrics.workerNanos() / 1_000_000L, metrics.submitted(), metrics.consumed(), metrics.peakQueued(),
            peakCharacters, peakBytes,
            backpressureYields, waitingTicks, maxElementsPerTick, referenceAddNanos / 1_000_000L, sharing
        );
    }

    private void cancel() {
        cancelled.set(true);
        pipeline.cancel();
        completion.cancel(false);
        ClientContext.execute(this::release);
    }

    public static void cancelAll() {
        List<TooltipFilterBuild> builds;
        synchronized (ACTIVE) {
            builds = List.copyOf(ACTIVE);
        }
        builds.forEach(TooltipFilterBuild::cancel);
    }

    private void release() {
        synchronized (ACTIVE) {
            ACTIVE.remove(this);
        }
        cache.clear();
        producer.clear();
        infos = List.of();
        elements = List.of();
        manager = null;
        hiddenState = null;
        parser = null;
        nativeFactory = null;
        adapter = null;
        connection = null;
        level = null;
        player = null;
        advancedSetting = null;
        tokens.clear();
        reference = null;
        nativeSearch = null;
        candidate = null;
        backend = null;
    }
}

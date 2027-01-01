package com.tonywww.jeioptimize.dev.client;

import com.tonywww.jeioptimize.platform.diagnostics.client.TraceKeys;
import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;
import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.core.runtime.JeiOptStartupProgressState;
import com.tonywww.jeioptimize.platform.dev.client.RecipeFocusCheck;
import com.tonywww.jeioptimize.platform.dev.client.ResultDigest;
import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.gui.ingredients.IListElementInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public final class JeiOptBenchmark {
    public static final boolean ENABLED = Boolean.getBoolean("jet.benchmark");
    // Some packs deliberately hide the grid for an empty filter or display a first-join screen.
    // Opt into a distinct endpoint so the measurement cannot be mistaken for a rendered sidebar.
    private static final boolean IMMEDIATE = Boolean.getBoolean("jet.benchmark.immediate");
    private static final boolean RUNTIME_ONLY = Boolean.getBoolean("jet.benchmark.runtimeOnly");
    private static final String[] DEFAULT_QUERIES = {"", "iron", "$attack", "$durability", "$energy", "$mana",
        "@minecraft", "@minecolonies", "$tool", "$a", "$zzzzzznotfound", "diamond"};
    private static final String[] QUERIES = queries();
    private static IJeiRuntime runtime;
    private static Object level;
    private static long worldStarted;
    private static long readyAt;
    private static long lastFrame, lastFrameId;
    private static int queryCursor;
    private static int readyTicks;
    private static boolean done;
    private static boolean opened;
    private static String previousFilter;
    private static IndexReloadCheck reloadCheck;
    private static int deferredVisibility;

    private JeiOptBenchmark() {}

    private static String[] queries() {
        String extra = System.getProperty("jet.benchmark.extraQueries", "");
        if (extra.isBlank()) return DEFAULT_QUERIES;
        var queries = new java.util.ArrayList<>(List.of(DEFAULT_QUERIES));
        for (String term : extra.split(";")) if (!term.isBlank()) queries.add(term.strip());
        return queries.toArray(String[]::new);
    }

    private static void settings(Minecraft client, String phase) {
        if (!StartupProfile.ENABLED) return;
        try {
            var options = client.options;
            String language = client.getLanguageManager().getSelected();
            String packs = TraceKeys.hash(client.getResourcePackRepository().getSelectedIds().toString());
            ModInfo.LOGGER.info("JET effective {} generation={} fps={} vsync={} distance={} effectiveDistance={} lang={} "
                    + "packs={} immediate={} warmupTicks={} firstQuery={} queries={} runtimeOnly={} traceStages={} "
                    + "disableNextGeneration={} disableFrameSlackScheduling={} disableCategoryNames={} "
                    + "experimentalCategoryNames={} persistSearchFragments={} directSuppliers={}",
                phase, JeiOptRuntimeState.currentGeneration(), options.framerateLimit().get(), options.enableVsync().get(),
                options.renderDistance().get(), options.getEffectiveRenderDistance(), language, packs, IMMEDIATE,
                IMMEDIATE ? 0 : 60, IMMEDIATE ? "iron" : "empty", QUERIES.length, RUNTIME_ONLY, StartupTrace.ENABLED,
                Boolean.getBoolean("jet.disableNextGeneration"), Boolean.getBoolean("jet.disableFrameSlackScheduling"),
                Boolean.getBoolean("jet.disableCategoryNames"), Boolean.getBoolean("jet.experimentalCategoryNames"),
                Boolean.getBoolean("jet.persistSearchFragments"),
                Boolean.getBoolean("jet.experimentalDirectSuppliers"));
            if (StartupTrace.ENABLED) StartupTrace.row("settings", phase, options.framerateLimit().get(),
                options.enableVsync().get(), options.renderDistance().get(), options.getEffectiveRenderDistance(), language,
                packs, IMMEDIATE, RUNTIME_ONLY, System.getProperty("jet.benchmark.tooltipPrefix", "$"), QUERIES.length);
        } catch (RuntimeException | LinkageError failure) {
            ModInfo.LOGGER.warn("JET benchmark could not read client settings", failure);
            if (StartupTrace.ENABLED) StartupTrace.row("error", "settings", phase);
        }
    }

    public static void runtimeAvailable(IJeiRuntime available) {
        if (ENABLED) {
            runtime = available;
        }
    }

    public static void visibilityDeferred() {
        deferredVisibility++;
    }

    public static void watchFilter(Object filter, List<? extends IListElementInfo<?>> infos) {
        if (!ENABLED) {
            return;
        }
        ModInfo.LOGGER.info("JET benchmark constructor visibility deferred: skipped={}, ingredients={}",
            deferredVisibility, infos.size());
        deferredVisibility = 0;
        if (Boolean.getBoolean("jet.benchmark.reloadDuringIndex")) {
            reloadCheck = new IndexReloadCheck(filter, infos);
        }
    }

    public static void clear() {
        StartupProfile.clear();
        reloadCheck = null;
        deferredVisibility = 0;
        runtime = null;
        level = null;
        previousFilter = null;
        worldStarted = 0;
        readyAt = 0;
        lastFrame = lastFrameId = 0;
        queryCursor = 0;
        readyTicks = 0;
        done = false;
        opened = false;
    }

    public static void tick(long tickStarted) {
        if (!ENABLED) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        if (level != minecraft.level) {
            level = minecraft.level;
            worldStarted = System.nanoTime();
            mark("world-ready", 0);
            settings(minecraft, "world-ready");
        }
        if (done) {
            return;
        }
        Sample tick = new Sample();
        tick.kind = "tick";
        tick.nanos = System.nanoTime() - tickStarted;
        tick.generation = JeiOptRuntimeState.currentGeneration();
        tick.commit();
        if (reloadCheck != null) {
            reloadCheck.tick(minecraft);
        }
        if (!RUNTIME_ONLY && !opened && minecraft.screen == null) {
            minecraft.setScreen(new InventoryScreen(minecraft.player));
            opened = true;
            ModInfo.LOGGER.info("JET benchmark inventory opened: generation={}, startupBlocked={}",
                JeiOptRuntimeState.currentGeneration(), JeiOptStartupProgressState.blocksJeiInput());
        }
        if (runtime == null || JeiOptStartupProgressState.blocksJeiInput()) {
            return;
        }
        if (reloadCheck != null) {
            if (!reloadCheck.verify()) {
                return;
            }
            reloadCheck = null;
        }
        if (RUNTIME_ONLY && readyAt == 0) {
            readyAt = System.nanoTime();
            StartupProfile.mark("runtime-ready");
            mark("runtime-ready", readyAt - worldStarted);
            ModInfo.LOGGER.info("JET benchmark runtime ready: generation={}, screen={}, worldToRuntimeMs={}",
                JeiOptRuntimeState.currentGeneration(), minecraft.screen == null ? "none" : minecraft.screen.getClass().getName(),
                (readyAt - worldStarted) / 1_000_000L);
        }
        int warmup = IMMEDIATE ? 0 : 60;
        if (readyAt == 0 || ++readyTicks <= warmup) {
            return;
        }
        if (readyTicks == warmup + 1 && Boolean.getBoolean("jet.benchmark.requireBookmarks")) {
            Object bookmarks = runtime.getBookmarkOverlay();
            try {
                if (!Boolean.TRUE.equals(bookmarks.getClass().getMethod("isListDisplayed").invoke(bookmarks))) {
                    throw new IllegalStateException("Saved bookmark overlay is not displayed");
                }
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Could not verify saved bookmark overlay", failure);
            }
            ModInfo.LOGGER.info("JET benchmark saved bookmark overlay verified after publication");
        }
        var filter = runtime.getIngredientFilter();
        if (previousFilter == null) {
            previousFilter = filter.getFilterText();
            settings(minecraft, "query-start");
            mark("query-start", System.nanoTime() - worldStarted);
        }
        if (queryCursor < QUERIES.length * 10) {
            int index = queryCursor % QUERIES.length;
            if (IMMEDIATE && index < 2) index = 1 - index; // first real search before the empty filter
            if ((IMMEDIATE || StartupTrace.ENABLED) && queryCursor == (IMMEDIATE ? 1 : 2) && StartupProfile.ENABLED
                && (StartupTrace.ENABLED || !System.getProperty("jet.benchmark.focus", "").isBlank())) {
                try (var timing = StartupProfile.phase("first-focus")) {
                    if (StartupTrace.ENABLED) StartupTrace.row("focus-pass", "first");
                    RecipeFocusCheck.run(runtime);
                    StartupProfile.mark("first-focus");
                } catch (RuntimeException | LinkageError failure) {
                    if (StartupTrace.ENABLED) StartupTrace.row("error", "first-focus", failure.getClass().getName());
                    ModInfo.LOGGER.warn("JET initial focus lookup failed", failure);
                }
            }
            Sample query = new Sample();
            query.kind = "query";
            query.generation = JeiOptRuntimeState.currentGeneration();
            query.index = index;
            String queryText = QUERIES[index];
            if (queryText.startsWith("$")) {
                queryText = System.getProperty("jet.benchmark.tooltipPrefix", "$") + queryText.substring(1);
            }
            boolean firstSearch = StartupProfile.active() && queryCursor == (IMMEDIATE ? 0 : 1);
            List<ItemStack> results;
            try (var phase = firstSearch ? StartupProfile.phase("first-search") : null) {
                long started = System.nanoTime();
                filter.setFilterText(queryText);
                try (var catalog = StartupTrace.ENABLED && (queryCursor < QUERIES.length || queryCursor >= QUERIES.length * 9)
                    ? StartupTrace.query(queryCursor < QUERIES.length ? "first" : "last", index) : null) {
                    results = filter.getFilteredIngredients(VanillaTypes.ITEM_STACK);
                }
                query.count = results.size();
                query.nanos = System.nanoTime() - started;
            }
            query.commit();
            if (firstSearch) {
                StartupProfile.mark("first-search");
            }
            boolean last = queryCursor >= QUERIES.length * 9;
            if (StartupProfile.ENABLED && (last || StartupTrace.ENABLED && queryCursor < QUERIES.length)) {
                try {
                    if (last && "iron".equals(queryText) && Boolean.getBoolean("jet.benchmark.traceIron")) {
                        RecipeFocusCheck.traceIron(results);
                    }
                    String pass = last ? "last" : "first";
                    ResultDigest digest = ResultDigest.of(runtime, results, StartupTrace.ENABLED
                        ? pass + "/" + index : null);
                    if (StartupTrace.ENABLED) StartupTrace.row("query", pass, index, TraceKeys.hash(queryText), results.size(),
                        digest.ordered(), digest.itemOrder(), digest.itemCounts(), digest.stackMultiset());
                    if (last) ModInfo.LOGGER.info("JET result index={} count={} sha256={} itemOrder={} itemCounts={} stackMultiset={}",
                        index, results.size(), digest.ordered(), digest.itemOrder(), digest.itemCounts(), digest.stackMultiset());
                } catch (RuntimeException | LinkageError failure) {
                    // Incomplete comparisons must be conspicuous, but cannot prevent the benchmark from exiting.
                    if (StartupTrace.ENABLED) StartupTrace.row("error", "digest", index, failure.getClass().getName());
                    ModInfo.LOGGER.warn("JET result digest unavailable for query {}", index, failure);
                }
            }
            queryCursor++;
            return;
        }
        if (StartupProfile.ENABLED && (!IMMEDIATE || StartupTrace.ENABLED)) {
            try (var timing = StartupProfile.phase(StartupTrace.ENABLED ? "last-focus" : "first-focus")) {
                if (StartupTrace.ENABLED) StartupTrace.row("focus-pass", "last");
                RecipeFocusCheck.run(runtime);
                if (StartupTrace.ENABLED || !System.getProperty("jet.benchmark.focus", "").isBlank()) {
                    StartupProfile.mark(StartupTrace.ENABLED ? "last-focus" : "first-focus");
                }
            } catch (RuntimeException | LinkageError failure) {
                if (StartupTrace.ENABLED) StartupTrace.row("error", "focus", failure.getClass().getName());
                ModInfo.LOGGER.warn("JET focus lookup failed", failure);
            }
        }
        filter.setFilterText(previousFilter);
        done = true;
        if (StartupTrace.ENABLED) StartupTrace.finish(JeiOptRuntimeState.currentGeneration(), true);
        mark("complete", System.nanoTime() - worldStarted);
        ModInfo.LOGGER.info("JET benchmark complete: queries={}, generation={}", queryCursor, JeiOptRuntimeState.currentGeneration());
        if (StartupProfile.ENABLED && Boolean.getBoolean("jet.benchmark.dumpReadyHeap")) {
            // Optional local MAT input. Run after the timed window and all functional probes.
            try {
                var bean = java.lang.management.ManagementFactory.getPlatformMXBean(
                    com.sun.management.HotSpotDiagnosticMXBean.class);
                bean.dumpHeap("ready.hprof", true);
                ModInfo.LOGGER.info("JET live heap saved to ready.hprof");
            } catch (java.io.IOException | RuntimeException | LinkageError failure) {
                ModInfo.LOGGER.warn("JET benchmark live heap unavailable", failure);
            }
        }
        if (Boolean.getBoolean("jet.benchmark.autoExit")) {
            minecraft.stop();
        }
    }

    public static void frame() {
        if (!ENABLED || done || worldStarted == 0 && !StartupProfile.ENABLED) {
            return;
        }
        long now = System.nanoTime();
        if (StartupProfile.active()) {
            StartupProfile.frame();
        } else if (worldStarted == 0) {
            // Keep the start of the frame which will enter JEI startup.
            lastFrame = now;
            lastFrameId = JeiOptClientTickQueue.frameId();
            return;
        }
        if (lastFrame != 0) {
            Sample frame = new Sample();
            frame.kind = "frame";
            frame.frameId = lastFrameId;
            frame.queueNs = JeiOptClientTickQueue.previousFrameWork();
            frame.nanos = now - lastFrame;
            frame.generation = JeiOptRuntimeState.currentGeneration();
            frame.commit();
        }
        lastFrame = now;
        lastFrameId = JeiOptClientTickQueue.frameId();
    }

    public static void sidebarDrawn() {
        if (!ENABLED || RUNTIME_ONLY || readyAt != 0 || worldStarted == 0 || runtime == null
            || JeiOptStartupProgressState.blocksJeiInput() || !runtime.getIngredientListOverlay().isListDisplayed()
            || runtime.getIngredientListOverlay().getVisibleIngredients(VanillaTypes.ITEM_STACK).isEmpty()) {
            return;
        }
        readyAt = System.nanoTime();
        StartupProfile.mark("sidebar");
        mark("sidebar-drawn", readyAt - worldStarted);
        ModInfo.LOGGER.info("JET benchmark sidebar drawn: worldToSidebarMs={}", (readyAt - worldStarted) / 1_000_000L);
    }

    private static void mark(String kind, long nanos) {
        Sample sample = new Sample();
        sample.kind = kind;
        sample.nanos = nanos;
        sample.generation = JeiOptRuntimeState.currentGeneration();
        sample.commit();
    }

    @Name("jet.Benchmark")
    @StackTrace(false)
    public static final class Sample extends Event {
        public String kind;
        public long frameId = JeiOptClientTickQueue.frameId();
        public long queueNs;
        public long nanos;
        public long generation;
        public int index;
        public int count;
    }
}

package com.tonywww.jeioptimize.core.diagnostics.client;

import com.tonywww.jeioptimize.platform.diagnostics.client.JeiPluginCallContext;
import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;

import java.util.HashMap;
import java.util.Map;

/** Batch metrics. Per-recipe events are deliberately limited to one requested category. */
public final class RecipeWork implements AutoCloseable {
    private static final ThreadLocal<RecipeWork> CURRENT = new ThreadLocal<>();
    private static final String PROBE = System.getProperty("jet.benchmark.recipeCategory", "jei_enchants:enchant");
    private final String category;
    private final RecipeWork parent;
    private final StartupProfile.Phase batch;
    private final StageCosts costs;
    private final long start;
    private final Map<String, Path> paths = new HashMap<>();
    private int attempted, accepted, slots, options, empty, links;
    private long firstStart, firstEnd, longest;
    private Entry entry;

    private RecipeWork(String category, int count, StartupProfile.Phase batch) {
        this.category = category;
        this.parent = CURRENT.get();
        this.batch = batch;
        this.batch.count = count;
        costs = StageCosts.recipe(category);
        start = System.nanoTime();
        CURRENT.set(this);
    }

    public static RecipeWork begin(String category, int count) {
        var batch = StartupProfile.phase("recipe-batch");
        if (batch == null) return null;
        if (StartupTrace.ENABLED) StartupTrace.row("batch", category, count);
        return new RecipeWork(category, count, batch);
    }

    public static void runPlugin(JeiPluginCallContext.ActivePluginCall call, Runnable action) {
        if (!StartupProfile.ENABLED) {
            JeiPluginCallContext.runWithPlugin(call, action);
            return;
        }
        RecipeWork previous = CURRENT.get();
        try {
            StartupTrace.runPlugin(call, action);
        } finally {
            // Exceptions escaping before an injected RETURN must not bleed into the next plugin.
            RecipeWork work;
            while ((work = CURRENT.get()) != null && work != previous) work.finish(false);
        }
    }

    public static Entry entry(Object recipe) {
        RecipeWork batch = CURRENT.get();
        if (batch == null) return null;
        if (batch.entry != null) batch.entry.complete(false, false);
        batch.entry = new Entry(batch, recipe);
        return batch.entry;
    }

    public static StartupProfile.Phase expansion(String phase) {
        RecipeWork work = CURRENT.get();
        if (work == null || work.entry == null) return null;
        var event = StartupProfile.phase(phase);
        if (event != null) event.detail = work.category + " row=" + work.attempted;
        return event;
    }

    public static void slot(int options) {
        RecipeWork work = CURRENT.get();
        if (work == null) return;
        work.slots++;
        work.options += options;
        if (options == 0) work.empty++;
    }

    public static void links(int count) {
        RecipeWork work = CURRENT.get();
        if (work != null) work.links += count;
    }

    public static void path(String reason, long nanos) {
        RecipeWork work = CURRENT.get();
        if (work != null) {
            Path totals = work.paths.computeIfAbsent(reason, ignored -> new Path());
            totals.count++;
            totals.nanos += nanos;
        }
    }

    private static final class Path {
        int count;
        long nanos;
    }

    public static final class Entry {
        private final RecipeWork owner;
        private final StartupTrace.Recipe trace;
        private final StartupProfile.Phase detail;
        private final long start;
        private final int slots, options, links, empty;

        private Entry(RecipeWork owner, Object recipe) {
            this.owner = owner;
            start = System.nanoTime();
            if (owner.attempted++ == 0) owner.firstStart = start;
            slots = owner.slots;
            options = owner.options;
            empty = owner.empty;
            links = owner.links;
            trace = StartupTrace.ENABLED ? StartupTrace.begin(owner.category, recipe) : null;
            detail = StageCosts.ENABLED && PROBE.equals(owner.category) ? StartupProfile.phase("recipe-entry") : null;
        }

        public void accepted(Object result) {
            complete(result instanceof Boolean ok ? ok : result != null, true);
        }

        private void complete(boolean ok, boolean returned) {
            if (owner.entry != this) return;
            owner.entry = null;
            long now = System.nanoTime();
            if (owner.attempted == 1) owner.firstEnd = now;
            owner.longest = Math.max(owner.longest, now - start);
            if (ok) owner.accepted++;
            if (trace != null) {
                if (returned) trace.accepted(ok);
                trace.close();
            }
            if (detail != null) {
                detail.count = owner.options - options;
                detail.detail = owner.category + " row=" + owner.attempted + " slots=" + (owner.slots - slots)
                    + " options=" + detail.count + " empty=" + (owner.empty - empty) + " links=" + (owner.links - links)
                    + " accepted=" + ok + " returned=" + returned;
                detail.close();
            }
        }
    }

    @Override public void close() {
        RecipeWork current;
        while ((current = CURRENT.get()) != null && current != this && current != parent) current.finish(false);
        if (CURRENT.get() == this) finish(true);
    }

    private void finish(boolean returned) {
        if (entry != null) entry.complete(false, false);
        if (parent == null) CURRENT.remove();
        else CURRENT.set(parent);
        if (costs != null) costs.close();
        boolean rowsObserved = attempted != 0 || batch.count == 0;
        boolean slotsObserved = slots > 0;
        StringBuilder result = new StringBuilder(category).append(" attempted=").append(rowsObserved ? attempted : -1)
            .append(" accepted=").append(rowsObserved ? accepted : -1).append(" slots=").append(slotsObserved ? slots : -1)
            .append(" options=").append(slotsObserved ? options : -1).append(" empty=").append(slotsObserved ? empty : -1)
            .append(" links=").append(slotsObserved ? links : -1).append(" returned=").append(returned)
            .append(" firstWaitNs=").append(attempted == 0 ? -1 : firstStart - start)
            .append(" firstNs=").append(attempted == 0 ? -1 : firstEnd - firstStart)
            .append(" maxNs=").append(attempted == 0 ? -1 : longest);
        paths.forEach((name, path) -> result.append(' ').append(name).append('=').append(path.count)
            .append(' ').append(name).append("Ns=").append(path.nanos));
        batch.detail = result.toString();
        batch.close();
    }
}

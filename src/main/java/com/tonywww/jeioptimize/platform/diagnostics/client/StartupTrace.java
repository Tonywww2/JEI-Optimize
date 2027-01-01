package com.tonywww.jeioptimize.platform.diagnostics.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.world.item.ItemStack;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collection;
import java.util.IdentityHashMap;
import java.util.List;

/**
 * Heavy correctness run, never part of a timing comparison. Rows are emitted in encounter
 * order, including duplicates. A registration number is local to one run, never a recipe key.
 */
public final class StartupTrace {
    public static final boolean ENABLED = Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile") && Boolean.getBoolean("jet.benchmark.traceStages");
    private static final ThreadLocal<Recipe> RECIPE = new ThreadLocal<>();
    private static final ThreadLocal<Focus> FOCUS = new ThreadLocal<>();
    private static final ThreadLocal<Catalog> CATALOG = new ThreadLocal<>();
    private static volatile StartupTrace current;

    private final long generation;
    private final BufferedWriter writer;
    private final IdentityHashMap<Object, Integer> numbers = new IdentityHashMap<>();
    private final IdentityHashMap<Object, Integer> ordinals = new IdentityHashMap<>();
    private final IdentityHashMap<Object, String> types = new IdentityHashMap<>();
    private final java.util.Set<String> typeNames = new java.util.HashSet<>();
    private int sequence;
    private volatile boolean closed;

    private StartupTrace(long generation, BufferedWriter writer) {
        this.generation = generation;
        this.writer = writer;
    }

    public static synchronized void start(long generation) {
        if (!ENABLED || !JeiOptRuntimeState.isCurrent(generation)) return;
        if (current != null) current.close("replaced");
        current = null;
        try {
            Path path = Files.createTempFile(Files.createDirectories(Path.of("logs")), "jet-trace-g" + generation + "-", ".tsv");
            var session = new StartupTrace(generation, Files.newBufferedWriter(path));
            session.write("format", 1, generation);
            current = session;
            ModInfo.LOGGER.info("JET diagnostic trace {}. Exclude this run from performance comparisons.", path);
        } catch (IOException | RuntimeException failure) {
            ModInfo.LOGGER.warn("JET trace unavailable", failure);
        }
    }

    public static synchronized void finish(long generation, boolean complete) {
        if (current != null && current.generation == generation) {
            current.close(complete ? "complete" : "cancelled");
            current = null;
        }
    }

    private static StartupTrace session() {
        StartupTrace trace = current;
        return trace != null && !trace.closed && trace.generation == JeiOptExecutors.currentJeiStartGeneration()
            && JeiOptRuntimeState.isCurrent(trace.generation) ? trace : null;
    }

    public static void row(String stage, Object... fields) {
        StartupTrace trace = session();
        if (trace != null) trace.write(stage, fields);
    }

    private synchronized void write(String stage, Object... fields) {
        if (closed) return;
        try {
            writer.write(stage);
            for (Object field : fields) {
                writer.write('\t');
                writer.write(String.valueOf(field).replace("\\", "\\\\").replace("\t", "\\t")
                    .replace("\n", "\\n").replace("\r", "\\r"));
            }
            writer.write('\n');
        } catch (IOException | RuntimeException failure) {
            closed = true;
            numbers.clear();
            ordinals.clear();
            types.clear();
            typeNames.clear();
            try { writer.close(); } catch (IOException ignored) {}
            ModInfo.LOGGER.warn("JET trace incomplete", failure);
        }
    }

    private synchronized void close(String reason) {
        if (closed) return;
        write("end", reason, sequence);
        closed = true;
        numbers.clear();
        ordinals.clear();
        types.clear();
        typeNames.clear();
        try {
            writer.close();
        } catch (IOException failure) {
            ModInfo.LOGGER.warn("JET trace could not be flushed", failure);
        }
    }

    public static void runPlugin(JeiPluginCallContext.ActivePluginCall call, Runnable action) {
        var trace = ENABLED ? session() : null;
        if (trace == null || trace.generation != call.generation()) {
            JeiPluginCallContext.runWithPlugin(call, action);
            return;
        }
        trace.write("plugin", call.phase(), call.pluginId(), call.pluginClass());
        try {
            JeiPluginCallContext.runWithPlugin(call, action);
            trace.write("plugin-result", call.phase(), call.pluginId(), "ok");
        } catch (RuntimeException | Error failure) {
            trace.write("plugin-result", call.phase(), call.pluginId(), failure.getClass().getName());
            throw failure;
        }
    }

    private synchronized String typeKey(Object type) {
        String key = types.get(type);
        if (key != null) return key;
        key = TraceKeys.type(type);
        if (closed || type == null || types.size() >= 4096) return "unresolved/type/" + key;
        if (!typeNames.add(key)) key = "unresolved/type/" + key + "/" + types.size();
        types.put(type, key);
        return key;
    }

    public static void visibility(String stage, int index, ITypedIngredient<?> typed, boolean visible) {
        var trace = session();
        if (trace == null) return;
        try {
            Object value = typed.getIngredient();
            synchronized (trace) {
                if (!trace.closed && trace.ordinals.size() < 262_144) trace.ordinals.putIfAbsent(typed, index);
            }
            trace.write(stage, index, visible, trace.typeKey(typed.getType()), TraceKeys.uid(value));
        } catch (RuntimeException | LinkageError failure) {
            row("error", stage, index, failure.getClass().getName());
        }
    }

    public static void station(String category, ITypedIngredient<?> station) {
        var trace = session();
        if (trace == null) return;
        try {
            trace.write("station", category, trace.typeKey(station.getType()), TraceKeys.uid(station.getIngredient()));
        } catch (RuntimeException | LinkageError failure) {
            trace.write("error", "station", category, failure.getClass().getName());
        }
    }

    public static void edit(String operation, String category, Collection<?> entries) {
        var trace = session();
        if (trace == null) return;
        if (entries == null) {
            trace.write("visibility-edit", operation, category);
            return;
        }
        // An arbitrary mod collection could be lazy or destructive. Do not traverse it twice.
        Class<?> impl = entries.getClass();
        if (impl != ArrayList.class && impl != List.of().getClass() && impl != List.of(0).getClass()) {
            trace.write("visibility-edit", operation, category, "unresolved/" + TraceKeys.type(entries));
            return;
        }
        synchronized (trace) {
            trace.write("visibility-edit", operation, category, entries.size());
            for (Object recipe : entries) {
                Integer index = trace.numbers.get(recipe);
                trace.write("visibility-edit", operation, category, index == null ? TraceKeys.recipe(recipe) : "row/" + index);
            }
        }
    }

    public static Recipe begin(String category, Object recipe) {
        StartupTrace trace = session();
        if (trace == null) return null;
        String id = TraceKeys.recipe(recipe);
        var call = JeiPluginCallContext.currentCall().orElse(null);
        if (call != null && call.generation() != trace.generation) return null;
        synchronized (trace) {
            if (trace.closed) return null;
            int index = ++trace.sequence;
            Integer first = trace.numbers.get(recipe);
            if (first == null && trace.numbers.size() < 1_000_000) trace.numbers.put(recipe, index);
            trace.write("input", index, call == null ? "unresolved/provider" : call.pluginId(),
                category, id, TraceKeys.type(recipe), first == null ? index : first);
            Recipe r = new Recipe(trace, index, RECIPE.get());
            RECIPE.set(r);
            return r;
        }
    }

    public static Recipe currentRecipe() {
        return RECIPE.get();
    }

    public static void role(String role) {
        Recipe entry = RECIPE.get();
        if (entry != null) entry.startRole(role);
    }

    public static void indexKey(boolean grouped, Object type, Object uid) {
        Recipe entry = RECIPE.get();
        if (entry == null || entry.role == null) return;
        String key = (grouped ? "group/" : "exact/") + entry.trace.typeKey(type) + "/" + TraceKeys.uid(uid);
        TraceKeys.append(entry.digest, key);
        if (key.contains("unresolved/")) entry.unknown++;
        entry.count++;
    }

    public static void posting(boolean grouped, Object type, Object uid) {
        Recipe entry = RECIPE.get();
        if (entry == null || entry.role == null) return;
        entry.postings.add((grouped ? "group/" : "exact/") + entry.trace.typeKey(type) + "/" + TraceKeys.uid(uid));
    }

    public static void ingredient(String role, Object type, Object ingredient, Object key) {
        Recipe entry = RECIPE.get();
        if (entry == null) return;
        try {
            String uid = TraceKeys.uid(key);
            String kind = entry.trace.typeKey(type);
            // The builder records the full stacks first. Do not ask the same item serializer twice per slot.
            String stack = !entry.capturedSlots && ingredient instanceof ItemStack value
                ? TraceKeys.stack(value) : TraceKeys.type(ingredient);
            entry.startRole(role);
            TraceKeys.append(entry.digest, kind);
            TraceKeys.append(entry.digest, uid);
            TraceKeys.append(entry.digest, stack);
            if (kind.startsWith("unresolved/") || uid.contains("unresolved/") || stack.startsWith("unresolved/")) entry.unknown++;
            entry.count++;
        } catch (RuntimeException | LinkageError failure) {
            entry.trace.write("error", "ingredient", entry.index, failure.getClass().getName());
        }
    }

    public static void written(Collection<?> keys) {
        Recipe entry = RECIPE.get();
        if (entry == null) return;
        try {
            // This container is a set. Iteration order is not the supplier's slot order.
            var values = new ArrayList<String>(keys.size());
            for (Object key : keys) values.add(TraceKeys.uid(key));
            values.sort(String::compareTo);
            var digest = TraceKeys.digest();
            for (String key : values) TraceKeys.append(digest, key);
            entry.trace.write("write", entry.index, entry.role, values.size(), TraceKeys.hex(digest));
        } catch (RuntimeException | LinkageError failure) {
            entry.trace.write("error", "write", entry.index, failure.getClass().getName());
        }
    }

    public static final class Recipe implements AutoCloseable {
        private final StartupTrace trace;
        private final int index;
        private final Recipe previous;
        private MessageDigest digest;
        private final ArrayList<String> postings = new ArrayList<>();
        private final IdentityHashMap<Object, Integer> identities = new IdentityHashMap<>();
        private final IdentityHashMap<Object, Boolean> invisible = new IdentityHashMap<>();
        private MessageDigest options;
        private int unresolvedOptions;
        private boolean capturedSlots;
        private String role;
        private int count, unknown;
        private String result = "exception";

        private Recipe(StartupTrace trace, int index, Recipe previous) {
            this.trace = trace;
            this.index = index;
            this.previous = previous;
        }

        public void field(String stage, Object... fields) {
            Object[] row = new Object[fields.length + 1];
            row[0] = index;
            System.arraycopy(fields, 0, row, 1, fields.length);
            trace.write(stage, row);
        }

        public void hideSlot(Object slot) {
            invisible.put(slot, true);
        }

        public boolean invisible(Object slot) {
            return invisible.containsKey(slot);
        }

        public void option(String role, int number, ITypedIngredient<?> typed, String display) {
            if (options == null) options = TraceKeys.digest();
            TraceKeys.append(options, display);
            if (typed == null) {
                TraceKeys.append(options, "empty");
                return;
            }
            Object value = typed.getIngredient();
            String id = TraceKeys.uid(value);
            String kind = trace.typeKey(typed.getType());
            if (id.contains("unresolved/") || kind.contains("unresolved/")) unresolvedOptions++;
            TraceKeys.append(options, kind);
            TraceKeys.append(options, id);
            TraceKeys.append(options, Integer.toString(identities.computeIfAbsent(typed, ignored -> identities.size())));
            TraceKeys.append(options, Integer.toString(identities.computeIfAbsent(value, ignored -> identities.size())));
        }

        public void endSlot(String role, int number) {
            capturedSlots = true;
            field("options", role, number, options == null ? "empty" : TraceKeys.hex(options), unresolvedOptions);
            options = null;
            unresolvedOptions = 0;
        }

        private void startRole(String next) {
            if (next.equals(role)) return;
            flush();
            role = next;
            digest = TraceKeys.digest();
            count = unknown = 0;
        }

        private void flush() {
            if (role == null) return;
            trace.write("role", index, role, count, TraceKeys.hex(digest), unknown);
            if (!postings.isEmpty()) {
                postings.sort(String::compareTo);
                var set = TraceKeys.digest();
                for (String key : postings) TraceKeys.append(set, key);
                trace.write("write", index, role, postings.size(), TraceKeys.hex(set));
                postings.clear();
            }
        }

        public void accepted(boolean accepted) {
            result = accepted ? "accepted" : "rejected";
        }

        @Override public void close() {
            if (previous == null) RECIPE.remove();
            else RECIPE.set(previous);
            flush();
            trace.write("accept", index, result);
        }
    }

    public static Catalog query(String pass, int index) {
        var trace = session();
        if (trace == null) return null;
        Catalog catalog = new Catalog(trace, pass, index, CATALOG.get());
        CATALOG.set(catalog);
        return catalog;
    }

    public static void beginVisible() {
        Catalog catalog = CATALOG.get();
        if (catalog != null) catalog.calls++;
    }

    public static void visible(ITypedIngredient<?> typed) {
        Catalog catalog = CATALOG.get();
        if (catalog == null) return;
        try {
            StartupTrace trace = catalog.trace;
            String kind = trace.typeKey(typed.getType());
            Integer ordinal;
            synchronized (trace) {
                ordinal = trace.ordinals.get(typed);
            }
            TraceKeys.append(catalog.digest, kind);
            // Registered elements are already identified by the initial visibility rows.
            // Only an addition or replaced wrapper needs its payload read again.
            String id = ordinal == null ? "added/" + TraceKeys.uid(typed.getIngredient()) : "initial/" + ordinal;
            TraceKeys.append(catalog.digest, id);
            if (kind.contains("unresolved/") || id.contains("unresolved/")) catalog.unknown++;
            catalog.entries++;
        } catch (RuntimeException | LinkageError failure) {
            catalog.trace.write("error", "catalog", failure.getClass().getName());
        }
    }

    public static final class Catalog implements AutoCloseable {
        private final StartupTrace trace;
        private final String pass;
        private final int index;
        private final Catalog previous;
        private final MessageDigest digest = TraceKeys.digest();
        private int calls, entries, unknown;

        private Catalog(StartupTrace trace, String pass, int index, Catalog previous) {
            this.trace = trace;
            this.pass = pass;
            this.index = index;
            this.previous = previous;
        }

        @Override public void close() {
            if (previous == null) CATALOG.remove();
            else CATALOG.set(previous);
            trace.write("catalog", pass, index, calls, entries, TraceKeys.hex(digest), unknown);
        }
    }

    public static Focus focus(String item, String role, String stack) {
        StartupTrace trace = session();
        if (trace == null) return null;
        var probe = new Focus(trace, FOCUS.get(), item, role);
        FOCUS.set(probe);
        trace.write("focus", item, role, stack);
        return probe;
    }

    public static void typedLookup(String category, Object type, Object exact, Object group, List<?> recipes, boolean grouped) {
        Focus focus = FOCUS.get();
        if (focus == null) return;
        String key = focus.trace.typeKey(type) + "/" + TraceKeys.uid(exact) + "/" + TraceKeys.uid(group);
        lookupKey(grouped ? "grouped-get" : "exact-get", category, key, recipes);
    }

    public static void lookup(String stage, String category, Object uid, List<?> recipes) {
        if (FOCUS.get() != null) lookupKey(stage, category, TraceKeys.uid(uid), recipes);
    }

    private static void lookupKey(String stage, String category, String key, List<?> recipes) {
        Focus focus = FOCUS.get();
        if (focus == null) return;
        StartupTrace trace = focus.trace;
        synchronized (trace) {
            trace.write(stage, focus.item, focus.role, category, key, recipes.size());
            int pos = 0;
            for (Object recipe : recipes) {
                Integer index = trace.numbers.get(recipe);
                trace.write(stage + "-entry", focus.item, focus.role, category, pos++,
                    index == null ? TraceKeys.recipe(recipe) : "row/" + index);
            }
        }
    }

    public record Focus(StartupTrace trace, Focus previous, String item, String role) implements AutoCloseable {
        @Override public void close() {
            if (previous == null) FOCUS.remove();
            else FOCUS.set(previous);
        }
    }
}

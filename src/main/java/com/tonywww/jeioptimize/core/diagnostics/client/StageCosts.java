package com.tonywww.jeioptimize.core.diagnostics.client;

import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;

import java.util.EnumMap;

/** Detailed runs only. Aggregate hot calls in a scoped stack, never emit one event per UID or word. */
public final class StageCosts implements AutoCloseable {
    public static final boolean ENABLED = StartupProfile.ENABLED && Boolean.getBoolean("jet.benchmark.detail");
    private static final ThreadLocal<StageCosts> ACTIVE = new ThreadLocal<>();
    public enum Part {
        GETTER, REPEAT_GETTER, TOOLTIP_EVENT, ATTRIBUTES, ENCHANTMENTS, TEXT, SPLIT, INDEX_PUT,
        SUPPLIER, LAYOUT, BUILD, UID, UNIQUE, WRITE, DIRECT, ORIGINAL, EXTENSION, EQUIPMENT, TOOL_SLOT,
        GT_WRAPPER, GT_WIDGETS, BLUEPRINT
    }

    private final StageCosts previous;
    private final String group;
    private final String label;
    private final long frameId;
    private final long generation = JeiOptExecutors.currentJeiStartGeneration();
    private final EnumMap<Part, Cost> costs = new EnumMap<>(Part.class);
    private final Cost[] stack = new Cost[32];
    private final long[] started = new long[32], nested = new long[32], allocations = new long[32];
    private int depth, incomplete;

    private StageCosts(String group, String label, long frameId) {
        this.group = group;
        this.label = label;
        this.frameId = frameId;
        previous = ACTIVE.get();
        ACTIVE.set(this);
    }

    public static StageCosts extraction() {
        return ENABLED && StartupProfile.active() ? new StageCosts("extract", "", JeiOptClientTickQueue.frameId()) : null;
    }

    public static StageCosts recipe(String label) {
        return ENABLED && StartupProfile.active() ? new StageCosts("recipe", label, 0) : null;
    }

    public static int start(Part part) {
        if (!ENABLED) return -1;
        StageCosts scope = ACTIVE.get();
        if (scope == null) return -1;
        if (scope.depth == scope.stack.length) {
            scope.incomplete++;
            return -1;
        }
        int slot = scope.depth++;
        scope.stack[slot] = scope.costs.computeIfAbsent(part, ignored -> new Cost());
        scope.nested[slot] = 0;
        scope.allocations[slot] = StartupProfile.Counters.allocated();
        scope.started[slot] = System.nanoTime();
        return slot;
    }

    public static void end(int slot) {
        end(slot, 1);
    }

    public static void end(int slot, int items) {
        if (slot < 0) return;
        StageCosts scope = ACTIVE.get();
        if (scope == null || slot >= scope.depth) return;
        long elapsed = System.nanoTime() - scope.started[slot];
        if (scope.depth != slot + 1) scope.incomplete += scope.depth - slot - 1;
        scope.depth = slot;
        Cost cost = scope.stack[slot];
        cost.calls++;
        cost.units += items;
        cost.wallNs += elapsed;
        cost.selfNs += Math.max(0, elapsed - scope.nested[slot]);
        if (slot > 0) scope.nested[slot - 1] += elapsed;
        long bytes = StartupProfile.Counters.allocated();
        long before = scope.allocations[slot];
        if (bytes < before || before < 0) cost.allocatedBytes = -1;
        else if (cost.allocatedBytes >= 0) cost.allocatedBytes += bytes - before;
    }

    @Override public void close() {
        if (previous == null) ACTIVE.remove();
        else ACTIVE.set(previous);
        for (var entry : costs.entrySet()) {
            Cost event = entry.getValue();
            event.generation = generation;
            event.frameId = frameId;
            event.group = group;
            event.detail = label;
            event.part = entry.getKey().name();
            event.incomplete = incomplete + depth;
            event.commit();
        }
    }

    @Name("jet.StageCost")
    @StackTrace(false)
    public static final class Cost extends Event {
        public long generation;
        public long frameId;
        public String group;
        public String detail;
        public String part;
        public long calls;
        public long units;
        public long wallNs;
        public long selfNs;
        public long allocatedBytes;
        public int incomplete;
    }
}

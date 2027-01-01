package com.tonywww.jeioptimize.core.diagnostics.client;

import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.core.ModInfo;
import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;

import java.lang.management.ManagementFactory;

/** Optional JFR spans. Nothing is sampled, logged or allocated per ingredient. */
public final class StartupProfile {
    public static final boolean ENABLED = Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile");
    private static volatile Window window;

    private StartupProfile() {}

    public static void start() {
        if (ENABLED) {
            window = new Window();
            mark("start");
        }
    }

    public static boolean active() {
        return ENABLED && window != null;
    }

    public static void frame() {
        Window current = window;
        if (current != null) {
            current.peakHeap = Math.max(current.peakHeap, heap());
        }
    }

    public static void mark(String milestone) {
        Window current = window;
        if (current == null) {
            return;
        }
        long elapsed = System.nanoTime() - current.started;
        long process = difference(Counters.process(), current.process);
        frame();
        Milestone point = new Milestone();
        point.milestone = milestone;
        point.elapsedNs = elapsed;
        point.processCpuNs = process;
        point.peakHeapBytes = current.peakHeap;
        point.commit();
        if (milestone.equals("sidebar") || milestone.equals("runtime-ready")) {
            current.reportIndexes();
            current.reportCsr(milestone);
        }
        ModInfo.LOGGER.info("JET profile {} elapsedNs={} processCpuNs={} peakHeapBytes={}",
            milestone, elapsed, process, current.peakHeap);
    }

    /** Per-map, single-writer counts only. Never retain an index, a UID or a recipe for profiling. */
    public static RecipeWrites recipeWrites() {
        Window current = window;
        if (current == null) {
            return null;
        }
        RecipeWrites writes = new RecipeWrites();
        synchronized (current) {
            current.indexes.add(writes);
        }
        return writes;
    }

    public static final class RecipeWrites {
        private long keys, edges, references;
        private long packedRows, packedKeys, packedCells, packedRecipes, verifiedEdges;

        public void record(boolean first, int addedReferences) {
            if (first) {
                keys++;
            }
            edges++;
            references += addedReferences;
        }

        public void packed(int rowKeys, int cells, int recipes, long checked) {
            verifiedEdges += checked;
            packedRows++;
            packedKeys += rowKeys;
            packedCells += cells;
            packedRecipes += recipes;
        }
    }

    public static void clear() {
        Window current = window;
        window = null;
        if (current != null) {
            current.reportCsr("clear");
        }
    }

    public static Handoff handoff(String label) {
        return active() ? new Handoff(label) : null;
    }

    /** All four timestamps use the same monotonic clock. A grouped handoff may span several ticks. */
    @Name("jet.ClientHandoff")
    @StackTrace(false)
    public static final class Handoff extends Event implements AutoCloseable {
        public long generation = JeiOptExecutors.currentJeiStartGeneration();
        public String detail;
        public long queuedNs;
        public long firstStartNs;
        public long lastEndNs;
        public long resumedNs;
        public long clientNs;
        public int slices;
        private transient long started;

        private Handoff(String label) {
            detail = label;
            queuedNs = System.nanoTime();
            begin();
        }

        public void beginClient() {
            started = System.nanoTime();
            if (slices++ == 0) firstStartNs = started;
        }

        public void endClient() {
            lastEndNs = System.nanoTime();
            clientNs += lastEndNs - started;
        }

        @Override public void close() {
            resumedNs = System.nanoTime();
            end();
            commit();
        }
    }

    public static Phase phase(String name) {
        return active() ? new Phase(name) : null;
    }

    private static long heap() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    private static long difference(long end, long start) {
        return start < 0 || end < start ? -1L : end - start;
    }

    private static final class Window {
        final long process = Counters.process();
        final long started = System.nanoTime();
        long peakHeap = heap();
        final java.util.List<RecipeWrites> indexes = new java.util.ArrayList<>();
        long reportedRows = -1;

        synchronized void reportIndexes() {
            long keys = 0, edges = 0, references = 0;
            for (RecipeWrites index : indexes) {
                keys += index.keys;
                edges += index.edges;
                references += index.references;
            }
            ModInfo.LOGGER.info("JET recipe index maps={} keys={} edges={} references={} shared={}",
                indexes.size(), keys, edges, references, edges - references);
        }

        /** A client-tick compaction may finish after the first sidebar draw. */
        synchronized void reportCsr(String milestone) {
            long rows = 0, keys = 0, cells = 0, recipes = 0, verified = 0;
            for (RecipeWrites index : indexes) {
                rows += index.packedRows;
                keys += index.packedKeys;
                cells += index.packedCells;
                recipes += index.packedRecipes;
                verified += index.verifiedEdges;
            }
            if (rows != reportedRows) {
                reportedRows = rows;
                ModInfo.LOGGER.info("JET recipe CSR phase={} rows={} keys={} ordinals={} recipeRefs={} verifiedEdges={}",
                    milestone, rows, keys, cells, recipes, verified);
            }
        }
    }

    /** JVM counters may be disabled. Never enable them on the user's behalf. */
    static final class Counters {
        static final java.lang.management.ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
        static final java.lang.management.OperatingSystemMXBean OS = ManagementFactory.getOperatingSystemMXBean();

        static long process() {
            return OS instanceof com.sun.management.OperatingSystemMXBean os ? os.getProcessCpuTime() : -1L;
        }

        static long cpu() {
            return THREADS.isCurrentThreadCpuTimeSupported() && THREADS.isThreadCpuTimeEnabled()
                ? THREADS.getCurrentThreadCpuTime() : -1L;
        }

        static long allocated() {
            return THREADS instanceof com.sun.management.ThreadMXBean threads
                && threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled()
                ? threads.getCurrentThreadAllocatedBytes() : -1L;
        }
    }

    @Name("jet.StartupMilestone")
    @StackTrace(false)
    public static final class Milestone extends Event {
        public long generation = JeiOptExecutors.currentJeiStartGeneration();
        public String milestone;
        public long elapsedNs;
        public long processCpuNs;
        public long peakHeapBytes;
    }

    @Name("jet.StartupPhase")
    @StackTrace(false)
    public static final class Phase extends Event implements AutoCloseable {
        public long generation = JeiOptExecutors.currentJeiStartGeneration();
        public String phase;
        public String detail;
        public int count;
        public long cpuNs;
        public long allocatedBytes;
        public long frameId;
        public long budgetNs;
        private final transient long cpuStart;
        private final transient long allocationStart;

        private Phase(String name) {
            phase = name;
            cpuStart = Counters.cpu();
            allocationStart = Counters.allocated();
            begin();
        }

        @Override
        public void close() {
            end();
            allocatedBytes = difference(Counters.allocated(), allocationStart);
            cpuNs = difference(Counters.cpu(), cpuStart);
            commit();
        }
    }
}

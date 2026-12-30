package com.tonywww.jeioptimize.core.diagnostics.client;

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

        public void record(boolean first, int addedReferences) {
            if (first) {
                keys++;
            }
            edges++;
            references += addedReferences;
        }
    }

    public static void clear() {
        window = null;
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
    }

    /** JVM counters may be disabled. Never enable them on the user's behalf. */
    private static final class Counters {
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
        public String milestone;
        public long elapsedNs;
        public long processCpuNs;
        public long peakHeapBytes;
    }

    @Name("jet.StartupPhase")
    @StackTrace(false)
    public static final class Phase extends Event implements AutoCloseable {
        public String phase;
        public String detail;
        public int count;
        public long cpuNs;
        public long allocatedBytes;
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

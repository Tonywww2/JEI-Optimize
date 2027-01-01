import jdk.jfr.Event;
import jdk.jfr.Name;
import jdk.jfr.Recording;

import java.nio.file.Path;

/** A small synthetic recording. No game classes, mods or instance files. */
public final class StartupProfileFixture {
    @Name("jet.StartupMilestone")
    static class Milestone extends Event {
        String milestone;
        long generation, elapsedNs, processCpuNs, peakHeapBytes;
        Milestone(long generation, String milestone) {
            this.generation = generation;
            this.milestone = milestone;
        }
    }

    @Name("jet.StartupPhase")
    static class Phase extends Event {
        long generation, cpuNs, allocatedBytes;
        int count = 7;
        String phase = "extract", detail = "";
    }

    @Name("jet.Benchmark")
    static class Benchmark extends Event {
        long generation, nanos, frameId;
        int count, index = 1;
        String kind;
        Benchmark(long generation, String kind, int count, long nanos) {
            this.generation = generation;
            this.kind = kind;
            this.count = count;
            this.nanos = nanos;
            this.frameId = generation;
        }
    }

    @Name("jet.QueueDrain")
    static class Drain extends Event {
        long generation, frameId, budgetNs = 8_000_000, childNs;
        boolean extra = true, scheduling = true;
        int fps = 60, items = 7;
        String head = "extract", outcome = "drained";
    }

    @Name("jet.QueueStep")
    static class Step extends Event {
        long generation, frameId;
        boolean extra = true, complete = true, failed = false;
        String kind = "extract";
        int items = 7;
    }

    private static void startup(long generation) throws InterruptedException {
        new Milestone(generation - 1, "start").commit();
        new Benchmark(generation - 1, "frame", 0, 777_000_000).commit();
        var drain = new Drain();
        var step = new Step();
        var phase = new Phase();
        drain.generation = step.generation = phase.generation = generation;
        drain.frameId = step.frameId = generation;
        drain.begin();
        Thread.sleep(2);
        step.begin();
        phase.begin();
        Thread.sleep(2);
        phase.commit();
        Thread.sleep(2);
        step.commit();
        drain.commit();
        new Benchmark(generation, "frame", 0, 54_000_000).commit();
        new Milestone(generation, "sidebar").commit();
        new Benchmark(generation - 1, "query", 999, 2_000_000).commit();
        new Benchmark(generation, "query", 10 + (int) generation, 2_000_000).commit();
    }

    public static void main(String[] args) throws Exception {
        try (var recording = new Recording()) {
            recording.start();
            startup(1);
            startup(2);
            recording.stop();
            recording.dump(Path.of(args[0]));
        }
    }
}

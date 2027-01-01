import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedMethod;
import jdk.jfr.consumer.RecordingFile;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** java scripts/StartupProfileSummary.java before.jfr after.jfr (one startup per file). */
public final class StartupProfileSummary {
    private static final Pattern COUNTER = Pattern.compile("([a-zA-Z]+)=([0-9]+)");
    private static final double MS = 1_000_000.0;
    private static final double MIB = 1_048_576.0;
    private static final boolean RECIPE_SAMPLES = Boolean.getBoolean("jet.profile.recipeSamples");
    private static final boolean COMPILER_LOAD = Boolean.getBoolean("jet.profile.compiler");

    public static void main(String[] args) throws IOException {
        if (args.length == 0) {
            throw new IllegalArgumentException("Supply at least one startup recording");
        }
        for (String arg : args) {
            System.out.println(arg);
            summarize(Path.of(arg));
        }
    }

    private static void summarize(Path path) throws IOException {
        List<RecordedEvent> events = new ArrayList<>();
        try (RecordingFile file = new RecordingFile(path)) {
            while (file.hasMoreEvents()) {
                RecordedEvent event = file.readEvent();
                String name = event.getEventType().getName();
                if (name.startsWith("jet.") || name.equals("jdk.CPULoad") || name.equals("jdk.GCPhasePause")) {
                    events.add(event);
                } else if (COMPILER_LOAD && (name.equals("jdk.CPUInformation") || name.equals("jdk.CompilerStatistics")
                    || name.equals("jdk.Compilation") || name.equals("jdk.ThreadCPULoad") && compilerThread(event))) {
                    events.add(event);
                } else if (RECIPE_SAMPLES && (name.equals("jdk.ExecutionSample") || name.equals("jdk.ObjectAllocationSample"))
                    && inRecipeIndex(event)) {
                    events.add(event);
                }
            }
        }
        events.sort(Comparator.comparing(RecordedEvent::getStartTime));
        Map<String, List<RecordedEvent>> phases = new TreeMap<>();
        List<RecordedEvent> frames = new ArrayList<>();
        Map<String, List<RecordedEvent>> handoffs = new TreeMap<>();
        List<RecordedEvent> queries = new ArrayList<>();
        Instant start = null;
        Instant ready = null;
        for (RecordedEvent event : events) {
            switch (event.getEventType().getName()) {
                case "jet.StartupMilestone" -> {
                    String name = event.getString("milestone");
                    if (name.equals("start")) {
                        if (start != null) {
                            throw new IllegalStateException("Multiple startups in " + path);
                        }
                        start = event.getStartTime();
                    } else if (name.equals("sidebar") || name.equals("runtime-ready")) {
                        ready = event.getStartTime();
                    }
                    print("%s wall=%.2fms processCPU=%.2fms heapPeak=%.2fMiB%n", name, event.getLong("elapsedNs") / MS,
                        ms(event.getLong("processCpuNs")), event.getLong("peakHeapBytes") / MIB);
                }
                case "jet.StartupPhase" -> {
                    String name = event.getString("phase");
                    // Stop/unload callbacks use the same registration wrapper.
                    if (ready == null || name.equals("first-search") || name.equals("first-focus")) {
                        phases.computeIfAbsent(name, key -> new ArrayList<>()).add(event);
                    }
                }
                case "jet.ClientHandoff" -> {
                    String label = event.getString("detail");
                    if (ready == null && start != null && label != null) {
                        String stage = label.split(" / ", 2)[0];
                        handoffs.computeIfAbsent(stage, key -> new ArrayList<>()).add(event);
                    }
                }
                case "jet.Benchmark" -> {
                    switch (event.getString("kind")) {
                        case "frame" -> frames.add(event);
                        case "query" -> queries.add(event);
                    }
                }
            }
        }
        if (start == null || ready == null || queries.isEmpty()) {
            throw new IllegalStateException("Missing startup, ready milestone or queries in " + path);
        }
        reportLoad("startup", events, start, ready);
        if (COMPILER_LOAD) {
            reportCompilerLoad(events, start, ready);
        }
        if (RECIPE_SAMPLES) {
            int samples = 0;
            long bytes = 0;
            for (var event : events) {
                if (event.getStartTime().isBefore(start) || event.getStartTime().isAfter(ready)) {
                    continue;
                }
                switch (event.getEventType().getName()) {
                    case "jdk.ExecutionSample" -> samples++;
                    case "jdk.ObjectAllocationSample" -> bytes += event.getLong("weight");
                }
            }
            print("recipe-index executionSamples=%d allocationSampleWeight=%.2fMiB%n", samples, bytes / MIB);
        }
        List<RecordedEvent> batches = phases.get("extract");
        if (batches != null && !batches.isEmpty()) {
            Instant first = batches.get(0).getStartTime();
            Instant last = batches.get(batches.size() - 1).getEndTime();
            phases.getOrDefault("registration", List.of()).stream()
                .filter(span -> !span.getEndTime().isAfter(first))
                .sorted(Comparator.comparing((RecordedEvent event) -> event.getDuration()).reversed()).limit(5)
                .forEach(span -> print("  before-extract %s %.2fms%n", span.getString("detail"), span.getDuration().toNanos() / MS));
            reportLoad("before-extract", events, start, first);
            reportLoad("extract", events, first, last);
            reportLoad("after-extract", events, last, ready);
        }
        reportFrames("startup", frames, start, ready);
        handoffs.forEach(StartupProfileSummary::reportHandoffs);
        phases.forEach((name, spans) -> reportPhase(name, spans, frames));
        reportBudget(phases, frames);
        RecordedEvent first = queries.stream().filter(q -> q.getInt("index") == 1).findFirst().orElseThrow();
        Map<Integer, Integer> counts = new TreeMap<>();
        int changes = 0;
        for (RecordedEvent query : queries) {
            int size = query.getInt("count");
            Integer previous = counts.put(query.getInt("index"), size);
            if (previous != null && previous != size) {
                changes++;
            }
        }
        print("queries=%d firstNonEmpty=%.2fms results=%d counts=%s changes=%d%n", queries.size(),
            first.getLong("nanos") / MS, first.getInt("count"), counts.values(), changes);
    }

    /** Optional sampled stacks include callees. Weights are estimates, never retained heap or elapsed time. */
    private static boolean inRecipeIndex(RecordedEvent event) {
        if (event.getStackTrace() == null) {
            return false;
        }
        for (var frame : event.getStackTrace().getFrames()) {
            var method = frame.getMethod();
            if (method != null) {
                String type = method.getType().getName();
                if (type.equals("mezz.jei.library.recipes.collect.IngredientToRecipesMap")
                    || type.startsWith("com.tonywww.jeioptimize.core.recipe.client.SharedRecipeIndex")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void reportHandoffs(String stage, List<RecordedEvent> events) {
        long queued = 0, work = 0, between = 0, resume = 0;
        int slices = 0, incomplete = 0;
        for (var e : events) {
            long begin = e.getLong("firstStartNs"), end = e.getLong("lastEndNs");
            long before = begin - e.getLong("queuedNs"), after = e.getLong("resumedNs") - end;
            long busy = e.getLong("clientNs");
            if (e.getInt("slices") == 0 || before < 0 || after < 0 || end - begin < busy) {
                incomplete++;
                continue;
            }
            queued += before;
            work += busy;
            between += end - begin - busy;
            resume += after;
            slices += e.getInt("slices");
        }
        print("handoff %s n=%d incomplete=%d slices=%d queueWait=%.2fms client=%.2fms gaps=%.2fms resume=%.2fms%n",
            stage, events.size(), incomplete, slices, queued / MS, work / MS, between / MS, resume / MS);
    }

    /** Queue time includes the callback. Frame, queue and callback are nested, never additive. */
    private static void reportBudget(Map<String, List<RecordedEvent>> phases, List<RecordedEvent> frames) {
        Map<Long, RecordedEvent> byId = new TreeMap<>();
        for (var frame : frames) {
            if (frame.hasField("frameId") && frame.hasField("queueNs") && frame.getLong("frameId") != 0) {
                byId.put(frame.getLong("frameId"), frame);
            }
        }
        if (byId.isEmpty()) return; // Older recordings have no frame IDs.
        for (String name : List.of("client-categories", "publication")) {
            int linked = 0, unlinked = 0, overruns = 0, slow = 0;
            long worst = -1, queue = 0, callback = 0, id = 0;
            for (var phase : phases.getOrDefault(name, List.of())) {
                var frame = phase.hasField("frameId") ? byId.get(phase.getLong("frameId")) : null;
                if (frame == null || !phase.hasField("budgetNs")) {
                    unlinked++;
                    continue;
                }
                linked++;
                long elapsed = phase.getDuration().toNanos();
                if (elapsed > phase.getLong("budgetNs")) overruns++;
                long total = frame.getLong("nanos");
                if (total > 50_000_000L) slow++;
                if (total > worst) {
                    worst = total;
                    id = frame.getLong("frameId");
                    queue = frame.getLong("queueNs");
                    callback = elapsed;
                }
            }
            if (linked != 0 || unlinked != 0) {
                print("budget %s linked=%d missing=%d overruns=%d over50=%d", name, linked, unlinked, overruns, slow);
                if (linked != 0) {
                    print(" worstFrameId=%d frame=%.2fms queue=%.2fms phase=%.2fms", id, worst / MS, queue / MS, callback / MS);
                }
                System.out.println();
            }
        }
    }

    private static void reportPhase(String name, List<RecordedEvent> spans, List<RecordedEvent> frames) {
        long total = 0, cpu = 0, allocated = 0, longest = 0, gaps = 0, count = 0;
        Instant last = null;
        for (RecordedEvent span : spans) {
            long duration = span.getDuration().toNanos();
            total += duration;
            longest = Math.max(longest, duration);
            cpu = sum(cpu, span.getLong("cpuNs"));
            allocated = sum(allocated, span.getLong("allocatedBytes"));
            count += span.getInt("count");
            if (last != null && last.isBefore(span.getStartTime())) {
                gaps += Duration.between(last, span.getStartTime()).toNanos();
            }
            if (last == null || last.isBefore(span.getEndTime())) {
                last = span.getEndTime();
            }
        }
        print("%s n=%d work=%.2fms max=%.2fms cpu=%.2fms alloc=%.2fMiB", name, spans.size(), total / MS,
            longest / MS, ms(cpu), allocated < 0 ? Double.NaN : allocated / MIB);
        if (name.equals("extract") || name.equals("seal") || name.equals("flush")) {
            if (name.equals("extract")) {
                long[] durations = spans.stream().mapToLong(span -> span.getDuration().toNanos()).sorted().toArray();
                print(" items=%d p95=%.2fms", count, p95(durations) / MS);
            }
            print(" gaps=%.2fms", gaps / MS);
        }
        System.out.println();
        if (name.equals("extract") || name.equals("minecolonies-job")) {
            Map<String, Long> counters = new TreeMap<>();
            for (RecordedEvent span : spans) {
                String detail = span.getString("detail");
                if (detail == null) {
                    continue;
                }
                var matcher = COUNTER.matcher(detail);
                while (matcher.find()) {
                    if (!matcher.group(1).equals("candidates")) {
                        counters.merge(matcher.group(1), Long.parseLong(matcher.group(2)), Long::sum);
                    }
                }
                if (detail.contains("disabled=true")) {
                    counters.merge("disabled", 1L, Long::sum);
                }
            }
            if (name.equals("minecolonies-job")) {
                counters.put("hits", count);
            }
            if (!counters.isEmpty()) {
                print("  %s%n", counters);
            }
        }
        reportFrames("  window", frames, spans.get(0).getStartTime(), last);
        if (name.equals("seal") || name.equals("flush") || name.equals("partial-flush")) {
            spans.forEach(s -> print("  %s keys=%d %.2fms%n", s.getString("detail"), s.getInt("count"), s.getDuration().toNanos() / MS));
        } else if (name.equals("registration") || name.equals("kubejs-item-scan")) {
            spans.stream().sorted(Comparator.comparing((RecordedEvent event) -> event.getDuration()).reversed()).limit(10)
                .forEach(s -> print("  %s %.2fms%n", s.getString("detail"), s.getDuration().toNanos() / MS));
        }
    }

    private static boolean compilerThread(RecordedEvent event) {
        var thread = event.getThread();
        if (thread == null) {
            return false;
        }
        String name = thread.getJavaName() == null ? thread.getOSName() : thread.getJavaName();
        return name != null && name.contains("CompilerThread");
    }

    // ThreadCPULoad is sampled and normalized to the machine. CompilerStatistics is cumulative
    // elapsed time across all compilers. These overlap and must never be added to one another.
    private static void reportCompilerLoad(List<RecordedEvent> events, Instant start, Instant end) {
        Map<Long, Instant> lastLoad = new TreeMap<>();
        RecordedEvent previous = null;
        int processors = 0, intervals = 0, recorded = 0, project = 0;
        long coverage = 0;
        double cpu = 0, elapsed = 0, count = 0;
        for (var event : events) {
            Instant now = event.getStartTime();
            switch (event.getEventType().getName()) {
                case "jdk.CPUInformation" -> processors = event.getInt("hwThreads");
                case "jdk.ThreadCPULoad" -> {
                    Instant last = lastLoad.put(event.getThread().getId(), now);
                    // The pack recordings sample every 10 seconds. Skip gaps and partial histories.
                    if (last == null || Duration.between(last, now).toMillis() > 15_000) {
                        continue;
                    }
                    long span = overlap(start, end, last, now);
                    double load = event.getFloat("user") + event.getFloat("system");
                    if (span > 0 && load >= 0) {
                        intervals++;
                        cpu += span * load;
                    }
                }
                case "jdk.CompilerStatistics" -> {
                    if (previous != null) {
                        Instant last = previous.getStartTime();
                        long span = overlap(start, end, last, now);
                        if (span > 0) {
                            double fraction = (double) span / Duration.between(last, now).toNanos();
                            coverage += span;
                            elapsed += fraction * event.getDuration("totalTimeSpent")
                                .minus(previous.getDuration("totalTimeSpent")).toNanos();
                            count += fraction * (event.getLong("compileCount") - previous.getLong("compileCount"));
                        }
                    }
                    previous = event;
                }
                case "jdk.Compilation" -> {
                    if (!now.isBefore(start) && now.isBefore(end)) {
                        // Includes only recorded top-level methods above this JFR's duration threshold.
                        recorded++;
                        RecordedMethod method = event.getValue("method");
                        if (method != null && method.getType().getName().startsWith("com.tonywww.jeioptimize.")) {
                            project++;
                        }
                    }
                }
            }
        }
        print("compiler cpuEstimate=%.2fms intervals=%d elapsedSum=%.2fms count=%.0f coverage=%.1f%% recorded=%d project=%d%n",
            intervals > 0 && processors > 0 ? cpu * processors / MS : Double.NaN, intervals,
            coverage > 0 ? elapsed / MS : Double.NaN, coverage > 0 ? count : Double.NaN,
            coverage * 100.0 / Duration.between(start, end).toNanos(), recorded, project);
    }

    // Each CPULoad sample covers the preceding interval. Clip both ends, including the sample
    // just after the measured endpoint. A partial interval gives only an estimate, especially for short runs.
    private static void reportLoad(String label, List<RecordedEvent> events, Instant start, Instant end) {
        Instant previous = null;
        long covered = 0;
        long pauses = 0;
        double machine = 0;
        double jvm = 0;
        for (RecordedEvent event : events) {
            switch (event.getEventType().getName()) {
                case "jdk.CPULoad" -> {
                    Instant now = event.getStartTime();
                    if (previous != null) {
                        long span = overlap(start, end, previous, now);
                        float load = event.getFloat("machineTotal");
                        float process = event.getFloat("jvmUser") + event.getFloat("jvmSystem");
                        if (load >= 0 && process >= 0) {
                            covered += span;
                            machine += span * (double) load;
                            jvm += span * (double) process;
                        }
                    }
                    previous = now;
                }
                case "jdk.GCPhasePause" -> pauses += overlap(start, end, event.getStartTime(), event.getEndTime());
            }
        }
        long elapsed = Duration.between(start, end).toNanos();
        if (elapsed > 0 && covered > 0) {
            print("load %s wall=%.2fms machine=%.2f%% jvm=%.2f%% residual=%.2f%% coverage=%.1f%% pause=%.2fms%n",
                label, elapsed / MS, 100 * machine / covered, 100 * jvm / covered,
                100 * (machine - jvm) / covered, 100.0 * covered / elapsed, pauses / MS);
        }
    }

    private static long overlap(Instant start, Instant end, Instant a, Instant b) {
        Instant left = a.isBefore(start) ? start : a;
        Instant right = b.isAfter(end) ? end : b;
        return left.isBefore(right) ? Duration.between(left, right).toNanos() : 0;
    }

    private static void reportFrames(String label, List<RecordedEvent> frames, Instant start, Instant end) {
        long longest = 0, sum = 0, slow = 0;
        List<Long> durations = new ArrayList<>();
        for (RecordedEvent frame : frames) {
            long duration = frame.getLong("nanos");
            Instant until = frame.getStartTime();
            if (until.isAfter(start) && until.minusNanos(duration).isBefore(end)) {
                longest = Math.max(longest, duration);
                durations.add(duration);
                if (duration > 50_000_000L) {
                    slow++;
                    sum += duration;
                }
            }
        }
        print("%s maxFrame=%.2fms over50=%d sum=%.2fms excess=%.2fms p95=%.2fms%n",
            label, longest / MS, slow, sum / MS, sum / MS - slow * 50,
            p95(durations.stream().mapToLong(Long::longValue).sorted().toArray()) / MS);
    }

    private static long p95(long[] sorted) {
        return sorted.length == 0 ? 0 : sorted[(int) Math.ceil(sorted.length * 0.95) - 1];
    }

    private static long sum(long a, long b) {
        return a < 0 || b < 0 ? -1 : a + b;
    }

    private static double ms(long nanos) {
        return nanos < 0 ? Double.NaN : nanos / MS;
    }

    private static void print(String format, Object... args) {
        System.out.printf(Locale.ROOT, format, args);
    }
}

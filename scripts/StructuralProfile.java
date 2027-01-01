import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedFrame;
import jdk.jfr.consumer.RecordedThread;
import jdk.jfr.consumer.RecordingFile;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Java 17+. Read only. java -Djet.profile.frames=true scripts/StructuralProfile.java client.jfr */
public final class StructuralProfile {
    private static final boolean FRAMES = Boolean.getBoolean("jet.profile.frames");
    private static final boolean BATCHES = Boolean.getBoolean("jet.profile.batches");
    private static final String PROBE = System.getProperty("jet.benchmark.recipeCategory", "jei_enchants:enchant");
    private static final double MS = 1_000_000d;

    private static long ns(Instant value) {
        return value.getEpochSecond() * 1_000_000_000L + value.getNano();
    }

    private static long start(RecordedEvent e) { return ns(e.getStartTime()); }
    private static long end(RecordedEvent e) { return ns(e.getEndTime()); }
    private static long duration(RecordedEvent e) { return e.getDuration().toNanos(); }
    private static String type(RecordedEvent e) { return e.getEventType().getName(); }
    private static String detail(RecordedEvent e) {
        String value = e.getString("detail");
        return value == null ? "" : value;
    }
    private static long thread(RecordedEvent e) {
        RecordedThread t = type(e).equals("jdk.ExecutionSample") ? e.getThread("sampledThread") : e.getThread();
        return t == null ? -1 : t.getJavaThreadId();
    }
    private static void out(String format, Object... args) { System.out.printf(Locale.ROOT, format + "%n", args); }
    private static String millis(long n) { return n < 0 ? "unknown" : String.format(Locale.ROOT, "%.3f", n / MS); }
    private static long sum(long a, long b) { return a < 0 || b < 0 ? -1 : a + b; }

    private record Span(long start, long end) {}
    /** Disjoint half-open intervals per Java thread. No wall time is charged twice within one group. */
    private static final class Intervals {
        final Map<Long, List<Span>> spans = new HashMap<>();

        void add(long thread, long from, long to) {
            if (thread < 0 || to <= from) return;
            spans.computeIfAbsent(thread, key -> new ArrayList<>()).add(new Span(from, to));
        }
        void add(RecordedEvent e) { add(thread(e), start(e), end(e)); }

        void merge() {
            for (var list : spans.values()) {
                list.sort(Comparator.comparingLong(Span::start));
                int n = 0;
                for (Span s : list) {
                    if (n == 0 || list.get(n - 1).end < s.start) list.set(n++, s);
                    else {
                        Span last = list.get(n - 1);
                        if (s.end > last.end) list.set(n - 1, new Span(last.start, s.end));
                    }
                }
                list.subList(n, list.size()).clear();
            }
        }
        long total() {
            long ns = 0;
            for (var list : spans.values()) for (Span s : list) ns += s.end - s.start;
            return ns;
        }
        long overlap(long thread, long from, long to, Intervals output) {
            var list = spans.get(thread);
            if (list == null || to <= from) return 0;
            int lo = 0, hi = list.size();
            while (lo < hi) {
                int mid = (lo + hi) >>> 1;
                if (list.get(mid).end <= from) lo = mid + 1;
                else hi = mid;
            }
            long total = 0;
            for (int i = lo; i < list.size() && list.get(i).start < to; i++) {
                Span s = list.get(i);
                long first = Math.max(from, s.start), last = Math.min(to, s.end);
                total += last - first;
                if (output != null) output.add(thread, first, last);
            }
            return total;
        }
        long overlap(RecordedEvent e) { return overlap(thread(e), start(e), end(e), null); }
    }

    private static final class Counts {
        long samples, bytes, allocations;
        void add(boolean sample, long weight) {
            if (sample) samples++;
            else {
                allocations++;
                bytes += weight;
            }
        }
    }

    private static final class Window {
        final Intervals times = new Intervals();
        final Intervals loading = new Intervals();
        final Counts total = new Counts();
        final Map<String, Counts> groups = new TreeMap<>();
        final Set<String> classes = new HashSet<>();

        void observe(RecordedEvent e, long tid, long at) {
            if (type(e).equals("jdk.ClassLoad")) {
                if (times.overlap(tid, at, end(e), loading) > 0 && e.getClass("loadedClass") != null) {
                    classes.add(e.getClass("loadedClass").getName());
                }
                return;
            }
            if (times.overlap(tid, at, at + 1, null) == 0) return;
            boolean sample = type(e).equals("jdk.ExecutionSample");
            long weight = sample ? 0 : e.getLong("weight");
            total.add(sample, weight);
            groups.computeIfAbsent(classify(e), key -> new Counts()).add(sample, weight);
        }
        void report(String name) {
            loading.merge();
            out("window %s threadUnionMs=%s samples=%d allocSamples=%d allocWeight=%d classNames=%d classLoadUnionMs=%s",
                name, millis(times.total()), total.samples, total.allocations, total.bytes, classes.size(),
                loading.spans.isEmpty() ? "unknown" : millis(loading.total()));
            groups.forEach((group, n) -> out("sample %s %s execution=%d/%d allocSamples=%d/%d allocWeight=%d/%d",
                name, group, n.samples, total.samples, n.allocations, total.allocations, n.bytes, total.bytes));
        }
    }

    /** Mutually exclusive labels inside each parent window. A stack can belong to several parent windows. */
    private static String classify(RecordedEvent event) {
        if (event.getStackTrace() == null) return "no-stack";
        int best = 100;
        String label = "other";
        for (RecordedFrame frame : event.getStackTrace().getFrames()) {
            if (!frame.isJavaFrame()) continue;
            var m = frame.getMethod();
            String name = m.getType().getName(), method = m.getName();
            String key = (name + "." + method).toLowerCase(Locale.ROOT);
            if (best > 0 && (key.contains("recipecategorysortingconfig") || key.contains("sortingconfig.getsortingsnapshot"))) {
                label = "category-visibility"; best = 0;
            } else if (best > 1 && (key.contains("regexholderset.") || key.contains("regexingredient.test"))) {
                // Regex expansion often runs inside remove(). Keep the leaf work separate from its caller.
                label = "regex"; best = 1;
            } else if (best > 2 && key.contains("removerecipeskubeevent.afterposted")) {
                label = "remove-recipes"; best = 2;
            } else if (best > 3 && key.contains("removeentrieskubeevent.remove")) {
                label = "remove-entries"; best = 3;
            } else if (best > 4 && (key.contains("onitemtooltip") || key.contains("itemtooltipevent"))) {
                label = "tooltip-listener-chain"; best = 4;
            } else if (best > 5 && key.contains("attribute")) {
                label = "attributes"; best = 5;
            } else if (best > 6 && key.contains("enchant") && !key.contains("jei_enchants")) {
                label = "enchantments"; best = 6;
            } else if (best > 7 && (key.contains("split") || key.contains("preparedsearchtext"))) {
                label = "text"; best = 7;
            } else if (best > 8 && (key.contains("searchstorage") || key.contains("suffixtree"))) {
                label = "index"; best = 8;
            } else if (best > 9 && key.contains("equipment")) {
                label = "equipment"; best = 9;
            } else if (best > 10 && key.contains("toolslot")) {
                label = "tool-slot"; best = 10;
            } else if (best > 11 && (key.contains("component") || key.contains("formattedtext"))) {
                label = "components"; best = 11;
            } else if (best > 12 && key.contains("getuid")) {
                label = "uid"; best = 12;
            } else if (best > 13 && (key.contains("ingredientuidindex") || key.contains("matchbuckets"))) {
                label = "uid-index"; best = 13;
            } else if (best > 14 && (key.contains("ingredienttorecipes") || key.contains("recipeingredienttable"))) {
                label = "posting"; best = 14;
            } else if (best > 15 && key.contains("extension")) {
                label = "extension"; best = 15;
            } else if (best > 16 && key.contains("classloader")) {
                label = "class-loader"; best = 16;
            } else if (best > 17 && name.contains("Category") && method.equals("<init>")) {
                label = "category-constructor"; best = 17;
            } else if (best > 18 && name.startsWith("net.minecraft.client.")) {
                label = "client"; best = 18;
            } else if (best > 19 && (key.contains("setrecipe") || key.contains("supplierbuilder"))) {
                label = "layout"; best = 19;
            }
        }
        return label;
    }

    private static final class Cost {
        long calls, units, wall, self, bytes, incomplete;
        void add(RecordedEvent e) {
            calls += e.getLong("calls");
            units += e.getLong("units");
            wall += e.getLong("wallNs");
            self += e.getLong("selfNs");
            bytes = sum(bytes, e.getLong("allocatedBytes"));
            incomplete += e.getInt("incomplete");
        }
    }

    private static final class Run {
        final Path file;
        final long from;
        long until = Long.MAX_VALUE, ready, generation = -1;
        final List<RecordedEvent> events = new ArrayList<>(), frames = new ArrayList<>();
        final Map<String, List<RecordedEvent>> phases = new TreeMap<>();
        final Map<String, Window> windows = new TreeMap<>();
        final Map<String, Cost> costs = new TreeMap<>();
        final Intervals steps = new Intervals(), extracts = new Intervals(), categories = new Intervals();
        final Map<Long, Long> frameLengths = new HashMap<>();

        Run(Path file, long from) { this.file = file; this.from = from; }
        void window(String label, RecordedEvent e) {
            windows.computeIfAbsent(label, k -> new Window()).times.add(e);
        }
        boolean belongs(RecordedEvent e) {
            return generation < 0 || !e.hasField("generation") || e.getLong("generation") == generation
                // The baseline clock is recorded just before beginStart advances the generation.
                || type(e).equals("jet.StartupMilestone") && e.getString("milestone").equals("start");
        }
        void index() {
            for (var e : events) {
                if (!type(e).equals("jet.StartupMilestone")) continue;
                String milestone = e.getString("milestone");
                if (milestone.equals("sidebar") || milestone.equals("runtime-ready")) {
                    ready = start(e);
                    if (e.hasField("generation")) generation = e.getLong("generation");
                    break;
                }
            }
            if (ready == 0) return;
            for (var e : events) {
                if (!belongs(e)) continue;
                switch (type(e)) {
                    case "jet.Benchmark" -> {
                        if (e.getString("kind").equals("frame")) {
                            frames.add(e);
                            if (e.hasField("frameId")) frameLengths.put(e.getLong("frameId"), e.getLong("nanos"));
                        }
                    }
                    case "jet.StartupPhase" -> {
                        String name = e.getString("phase");
                        String info = detail(e);
                        if (start(e) > ready && !name.endsWith("focus") && !name.equals("first-search")
                            && !name.startsWith("search-order-")) continue;
                        phases.computeIfAbsent(name, k -> new ArrayList<>()).add(e);
                        if (name.equals("extract")) {
                            extracts.add(e);
                            window("extract", e);
                        }
                        if (name.equals("registration")) {
                            String lower = info.toLowerCase(Locale.ROOT);
                            if (lower.startsWith("registering categories")) {
                                categories.add(e);
                                if (lower.contains("vanillaplugin")) window("vanilla-categories", e);
                            }
                            if (lower.startsWith("sending runtime") && lower.contains("kubejs")) window("kubejs-runtime", e);
                            if (lower.startsWith("registering recipes")) {
                                for (String mod : List.of("minecolonies", "gtceu", "gregtech", "create", "silentgear", "jei_enchants")) {
                                    if (lower.contains(mod)) window("plugin/" + mod, e);
                                }
                            }
                        }
                        if (name.equals("recipe-batch")) {
                            String recipe = info.split(" ", 2)[0];
                            if (recipe.equals(PROBE)) window("probe/" + recipe, e);
                            for (String ns : List.of("minecolonies", "gtceu", "create", "silentgear", "minecraft")) {
                                if (recipe.startsWith(ns + ":")) window("recipes/" + ns, e);
                            }
                        }
                        if (name.startsWith("enchants-") || name.startsWith("kubejs-") || name.startsWith("vanilla-") || name.equals("category-visibility")
                            || name.equals("create-generator") || name.equals("minecolonies-job")) window(name, e);
                    }
                    case "jet.QueueStep" -> { if (e.getBoolean("extra")) steps.add(e); }
                    case "jet.StageCost" -> {
                        String label = detail(e);
                        if (!label.isBlank() && !label.equals(PROBE)) label = label.split(":", 2)[0];
                        String key = e.getString("group") + "/" + label + "/" + e.getString("part");
                        costs.computeIfAbsent(key, k -> new Cost()).add(e);
                    }
                }
            }
            steps.merge();
            extracts.merge();
            categories.merge();
            windows.values().forEach(w -> w.times.merge());
        }

        void samples(RecordedEvent e) {
            long timestamp = start(e);
            if (timestamp < from || timestamp >= ready) return;
            long tid = thread(e);
            if (tid >= 0) for (Window w : windows.values()) w.observe(e, tid, timestamp);
        }

        void report() {
            out("%nrun file=%s generation=%s start=%s", file.getFileName(), generation < 0 ? "unknown" : Long.toString(generation),
                Instant.ofEpochSecond(from / 1_000_000_000L, from % 1_000_000_000L));
            if (ready == 0) {
                out("incomplete startup, no sidebar or runtime-ready mark");
                return;
            }
            boolean first = true;
            for (var e : events) {
                if (!belongs(e)) continue;
                if (type(e).equals("jet.StartupMilestone")) {
                    out("mark %s elapsedMs=%s processMs=%s peakUsedHeapBytes=%d", e.getString("milestone"),
                        millis(e.getLong("elapsedNs")), millis(e.getLong("processCpuNs")), e.getLong("peakHeapBytes"));
                } else if (type(e).equals("jet.Benchmark") && e.getString("kind").equals("query")
                    && e.getInt("index") == 1 && first) {
                    out("firstIron durationMs=%s count=%d frame=%s", millis(e.getLong("nanos")), e.getInt("count"),
                        e.hasField("frameId") ? Long.toString(e.getLong("frameId")) : "unknown");
                    first = false;
                } else if (type(e).equals("jet.ClientHandoff") && detail(e).startsWith("Registering categories")) {
                    long client = e.getLong("clientNs");
                    out("handoff categories slices=%d wallMs=%s clientMs=%s outsideSlicesMs=%s",
                        e.getInt("slices"), millis(duration(e)), millis(client), millis(Math.max(0, duration(e) - client)));
                }
            }
            if (first) out("incomplete startup, no iron query");
            reportFrames();
            reportQueue();
            reportPhases();
            windows.forEach((label, window) -> window.report(label));
            if (costs.isEmpty()) out("detail costs unknown, no jet.StageCost events");
            costs.forEach((name, c) -> out("part %s calls=%d units=%d inclusiveMs=%s residualMs=%s allocatedBytes=%d incomplete=%d",
                name, c.calls, c.units, millis(c.wall), millis(c.self), c.bytes, c.incomplete));
        }

        void reportFrames() {
            long excess = 0, longest = 0;
            int n = 0, slow = 0;
            for (var f : frames) {
                long time = f.getLong("nanos");
                if (start(f) - time >= ready) continue;
                longest = Math.max(time, longest);
                n++;
                if (time > 50_000_000L) {
                    slow++;
                    excess += time - 50_000_000L;
                }
            }
            if (n == 0) out("frames unknown (no observations)");
            else out("frames n=%d over50=%d excessMs=%s longestMs=%s", n, slow, millis(excess), millis(longest));
            for (String key : List.of("publication", "category-visibility", "first-search", "first-focus", "runtime-refresh")) {
                var spans = phases.get(key);
                if (spans == null) continue;
                var seen = new HashSet<Long>();
                for (var span : spans) {
                    for (int index = 0; index < frames.size(); index++) {
                        var f = frames.get(index);
                        if (start(f) <= start(span) || start(f) - f.getLong("nanos") >= end(span)) continue;
                        if (!f.hasField("frameId")) {
                            // Legacy recordings expose only timestamps. Do not invent a game frame ID.
                            if (!seen.add((long) index)) continue;
                            out("adjacent %s recordedOrdinal=%d beforeMs=%s currentMs=%s afterMs=%s", key, index + 1,
                                index == 0 ? "unknown" : millis(frames.get(index - 1).getLong("nanos")), millis(f.getLong("nanos")),
                                index + 1 == frames.size() ? "unknown" : millis(frames.get(index + 1).getLong("nanos")));
                        } else {
                            long id = f.getLong("frameId");
                            if (!seen.add(id)) continue;
                            out("adjacent %s frame=%d beforeMs=%s currentMs=%s afterMs=%s", key, id,
                                millis(frameLengths.getOrDefault(id - 1, -1L)), millis(f.getLong("nanos")),
                                millis(frameLengths.getOrDefault(id + 1, -1L)));
                        }
                    }
                }
            }
        }

        void reportQueue() {
            var outcomes = new TreeMap<String, Integer>();
            var work = new TreeMap<String, long[]>();
            int visits = 0, eligible = 0, slack = 0, extra = 0, limit = 0;
            long wall = 0, child = 0, extraction = 0, measured = 0;
            for (var e : events) {
                if (start(e) > ready || !type(e).equals("jet.QueueDrain") && !type(e).equals("jet.QueueStep")) continue;
                if (generation >= 0 && generation != e.getLong("generation")) continue;
                boolean additional = e.getBoolean("extra");
                String path = additional ? "extra" : "tick";
                long id = e.getLong("frameId");
                if (type(e).equals("jet.QueueStep")) {
                    String kind = path + "/" + e.getString("kind");
                    long[] values = work.computeIfAbsent(kind, k -> new long[5]);
                    values[0]++;
                    values[1] += e.getInt("items");
                    values[2] += duration(e);
                    if (e.getBoolean("failed")) values[3]++;
                    if (e.getBoolean("complete")) values[4]++;
                    if (FRAMES) out("step frame=%d kind=%s items=%d durationMs=%s", id, kind, e.getInt("items"), millis(duration(e)));
                    continue;
                }
                String outcome = e.getString("outcome");
                outcomes.merge(path + "/" + outcome + "/" + e.getString("head"), 1, Integer::sum);
                if (FRAMES) out("drain frame=%d kind=%s head=%s outcome=%s limit=%d enabled=%s items=%d budgetMs=%s durationMs=%s",
                    id, path, e.getString("head"), outcome, e.getInt("fps"), e.getBoolean("scheduling"),
                    e.getInt("items"), millis(e.getLong("budgetNs")), millis(duration(e)));
                if (!additional) continue;
                visits++;
                limit = e.getInt("fps");
                if (Set.of("disabled", "nested", "no-start-or-tick-spent", "error").contains(outcome)) continue;
                eligible++;
                if (e.getLong("budgetNs") <= 0) continue;
                slack++;
                if (!outcome.equals("drained") && !outcome.equals("no-active-step")) continue;
                extra++;
                measured += e.getLong("childNs");
                child += steps.overlap(e);
                extraction += extracts.overlap(e);
                wall += duration(e);
            }
            if (outcomes.isEmpty()) {
                out("queue unknown (no jet.QueueDrain events)");
                return;
            }
            out("queue limiterVisits=%d eligibleFrames=%d slackFrames=%d extraDrains=%d lastLimit=%d outcomes=%s",
                visits, eligible, slack, extra, limit, outcomes);
            out("extra intervalMs=%s stepUnionMs=%s stepClockMs=%s extractOverlapMs=%s residualMs=%s",
                millis(wall), millis(child), millis(measured), millis(extraction), millis(wall - child));
            if (visits == 0) out("limiter coverage unknown, inspect rawLimiterVisits and runtime FPS in the client log");
            work.forEach((k, v) -> out("work %s steps=%d items=%d wallMs=%s failed=%d completed=%d",
                k, v[0], v[1], millis(v[2]), v[3], v[4]));
        }

        void reportPhases() {
            Map<String, Long> counters = new TreeMap<>();
            for (var entry : phases.entrySet()) {
                String name = entry.getKey();
                var spans = entry.getValue();
                long summed = 0, max = 0, cpu = 0, bytes = 0, count = 0, last = 0, inner = 0;
                boolean separate = name.equals("client-categories");
                for (var e : spans) {
                    String info = detail(e);
                    count += e.getInt("count");
                    summed += duration(e);
                    last = Math.max(last, end(e));
                    max = Math.max(max, duration(e));
                    cpu = sum(cpu, e.getLong("cpuNs"));
                    bytes = sum(bytes, e.getLong("allocatedBytes"));
                    if (separate) inner += categories.overlap(e);
                    if (name.equals("category-visibility") || name.equals("kubejs-regex-scan")) {
                        for (String term : info.split(" ")) {
                            String[] parts = term.split("=", 2);
                            if (parts.length == 2 && parts[1].matches("[0-9]+")) {
                                counters.merge(name + "/" + parts[0], Long.parseLong(parts[1]), Long::sum);
                            }
                        }
                    }
                    if (name.startsWith("search-order") || name.startsWith("sort-") || name.startsWith("enchants-") || name.equals("recipe-entry")
                        || name.equals("minecolonies-job") || name.equals("create-generator")
                        || name.equals("recipe-batch") && (BATCHES || info.startsWith(PROBE + " ")
                            || info.contains("Direct=") || info.contains("Control=") || info.contains("craftExtension="))
                        || name.equals("registration") && (info.contains("VanillaPlugin") || info.contains("kubejs"))) {
                        out("detail %s count=%d elapsedMs=%s cpuMs=%s allocatedBytes=%d %s", name, e.getInt("count"),
                            millis(duration(e)), millis(e.getLong("cpuNs")), e.getLong("allocatedBytes"), info);
                    }
                }
                out("phase %s calls=%d items=%d spanMs=%s inclusiveMs=%s maxMs=%s cpuMs=%s allocatedBytes=%d", name,
                    spans.size(), count, millis(last - start(spans.get(0))), millis(summed), millis(max), millis(cpu), bytes);
                if (separate) out("category dispatch insideSlicesOutsideCallbacksMs=%s", millis(summed - inner));
            }
            out("counters %s", counters);
            for (String key : List.of("category-visibility", "kubejs-remove-entries", "kubejs-remove-recipes",
                "kubejs-regex-scan", "extract", "recipe-batch")) {
                if (!phases.containsKey(key)) out("phase %s unknown (no observations)", key);
            }
        }
    }

    private static void analyze(Path file) throws IOException {
        var events = new ArrayList<RecordedEvent>();
        try (var stream = new RecordingFile(file)) {
            while (stream.hasMoreEvents()) {
                var e = stream.readEvent();
                if (type(e).startsWith("jet.")) events.add(e);
            }
        }
        events.sort(Comparator.comparingLong(StructuralProfile::start));
        List<Run> runs = new ArrayList<>();
        Run current = null;
        for (var e : events) {
            if (type(e).equals("jet.StartupMilestone") && e.getString("milestone").equals("start")) {
                if (current != null) current.until = start(e);
                current = new Run(file, start(e));
                runs.add(current);
            }
            if (current != null) current.events.add(e);
        }
        if (runs.isEmpty()) throw new IllegalArgumentException("No JET startup in " + file);
        runs.forEach(Run::index);
        // Do not retain every stack sample or class-load event from the full modpack launch.
        try (var stream = new RecordingFile(file)) {
            while (stream.hasMoreEvents()) {
                var e = stream.readEvent();
                switch (type(e)) {
                    case "jdk.ExecutionSample", "jdk.ObjectAllocationSample", "jdk.ClassLoad" -> {
                        for (var run : runs) {
                            if (start(e) >= run.from && start(e) < run.until) {
                                run.samples(e);
                                break;
                            }
                        }
                    }
                }
            }
        }
        runs.forEach(Run::report);
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 0) throw new IllegalArgumentException("Provide at least one .jfr file");
        for (String arg : args) analyze(Path.of(arg));
    }
}

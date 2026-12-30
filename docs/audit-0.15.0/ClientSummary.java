import jdk.jfr.consumer.RecordingFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Offline audit. Pass one series name and the corresponding game directories in run order. */
public final class ClientSummary {
    record Point(String kind, Instant at, long ns, int index, int count) {
        boolean in(Instant a, Instant b) {
            if (kind.equals("frame")) return at.isAfter(a) && at.minusNanos(ns).isBefore(b);
            return !at.isBefore(a) && !at.isAfter(b);
        }
    }

    record Cpu(long at, long process, long render, long startup) {}

    static void require(boolean ok, String message) {
        if (!ok) throw new IllegalArgumentException(message);
    }

    static List<Cpu> readCpu(Path path) throws IOException {
        var rows = new ArrayList<Cpu>();
        if (!Files.exists(path)) return rows;
        for (String line : Files.readAllLines(path)) {
            String[] f = line.split(",");
            if (f.length == 7 && f[6].equals("Render thread")) {
                rows.add(new Cpu(Long.parseLong(f[0]), Long.parseLong(f[1]), Long.parseLong(f[2]), Long.parseLong(f[3])));
            }
        }
        require(!rows.isEmpty(), "No render thread samples in " + path);
        return rows;
    }

    static Cpu nearest(List<Cpu> data, long ts) {
        return data.stream().min(Comparator.comparingLong(c -> Math.abs(c.at - ts))).orElseThrow();
    }

    static String counters(List<Cpu> data, long a, long b, boolean tick) {
        if (data.isEmpty() || (tick && b - a < 150)) return tick ? "," : ",,,";
        Cpu x = nearest(data, a);
        Cpu y = nearest(data, b);
        long skew = Math.max(Math.abs(x.at - a), Math.abs(y.at - b));
        require(skew <= 150, "Missing CPU endpoint at " + a + " or " + b);
        double render = (y.render - x.render) / 1e6;
        if (tick) return String.format("%.1f,%d", render, skew);
        return String.format("%.1f,%.1f,%.1f,%d", (y.process - x.process) / 1e6,
            render, (y.startup - x.startup) / 1e6, skew);
    }

    // Log timestamps in these dev runs use local time with milliseconds.
    static long logTime(String log, String key, long ref) {
        var match = Pattern.compile("(\\d\\d:\\d\\d:\\d\\d\\.\\d\\d\\d)\\].*?" + Pattern.quote(key)).matcher(log);
        require(match.find(), "Missing log line for " + key);
        var zone = ZoneId.systemDefault();
        var day = Instant.ofEpochMilli(ref).atZone(zone).toLocalDate();
        long ts = LocalTime.parse(match.group(1)).atDate(day).atZone(zone).toInstant().toEpochMilli();
        require(!match.find(), "Multiple log lines for " + key);
        if (ts > ref + 43_200_000L) ts -= 86_400_000L;
        if (ts < ref - 43_200_000L) ts += 86_400_000L;
        return ts;
    }

    static String value(String log, String pattern) {
        var match = Pattern.compile(pattern).matcher(log);
        return match.find() ? match.group(1) : "";
    }

    static boolean flag(String config, String name) {
        var match = Pattern.compile("(?m)^\\s*" + name + "\\s*=\\s*(true|false)\\b").matcher(config);
        require(match.find(), "Missing config flag " + name);
        return Boolean.parseBoolean(match.group(1));
    }

    static double percentile(List<Point> points, double p) {
        int rank = (int) Math.ceil(points.size() * p);
        return points.stream().mapToLong(Point::ns).sorted().skip(rank - 1).findFirst().orElseThrow() / 1e6;
    }

    static void analyze(Path run, String series, int seq, int[] counts) throws IOException {
        String log = Files.readString(run.resolve("logs/latest.log"));
        String cfg = Files.readString(run.resolve("config/justenoughthreads-client.toml"));
        boolean enabled = flag(cfg, "enabled");
        boolean batch = flag(cfg, "asyncIngredientFilter");
        require(batch == flag(cfg, "deferredIngredientFilter") && flag(cfg, "asyncStartup"), "Unexpected async flags");
        String mode = !enabled ? "off" : batch ? "on" : "native";
        require(enabled == log.contains("[justenoughthreads-start/INFO]"), "Wrong startup path " + run);
        require(log.contains("JET benchmark complete: queries=120"), "Incomplete benchmark " + run);
        List<Cpu> cpu = readCpu(run.resolve("cpu.csv"));
        var points = new ArrayList<Point>();
        var sampled = new ArrayList<jdk.jfr.consumer.RecordedEvent>();
        long renderThread = -1;
        Map<String, Instant> markers = new HashMap<>();
        try (var file = new RecordingFile(run.resolve("recording.jfr"))) {
            while (file.hasMoreEvents()) {
                var e = file.readEvent();
                Instant at = e.getStartTime();
                switch (e.getEventType().getName()) {
                    case "jet.Benchmark" -> {
                        String kind = e.getString("kind");
                        if (kind.equals("query")) renderThread = e.getThread().getJavaThreadId();
                        points.add(new Point(kind, at, e.getLong("nanos"), e.getInt("index"), e.getInt("count")));
                        if (!List.of("tick", "frame", "query").contains(kind)) {
                            require(markers.put(kind, at) == null, "Repeated marker " + kind);
                        }
                    }
                    case "jdk.ExecutionSample", "jdk.ObjectAllocationSample" -> sampled.add(e);
                    case "jdk.GarbageCollection" -> points.add(new Point("gc", at, e.getDuration("sumOfPauses").toNanos(), 0, 0));
                }
            }
        }
        Instant world = markers.get("world-ready");
        Instant side = markers.get("sidebar-drawn");
        Instant query = markers.get("query-start");
        Instant done = markers.get("complete");
        long end = side.toEpochMilli();
        long start = logTime(log, "Starting JEI...", end);
        long opened = logTime(log, "JET benchmark inventory opened:", end);
        require(world.isBefore(side) && side.isBefore(query) && query.isBefore(done)
            && start < opened && opened <= end + 3, "Unexpected benchmark order " + run);
        points.sort(Comparator.comparing(Point::at));
        var ticks = points.stream().filter(p -> p.kind.equals("tick") && p.in(world, side)).toList();
        var frames = points.stream().filter(p -> p.kind.equals("frame") && p.in(world, side)).toList();
        var ready = points.stream().filter(p -> p.kind.equals("frame") && p.in(side, query)).toList();
        var queries = points.stream().filter(p -> p.kind.equals("query") && p.in(query, done)).toList();
        require(queries.size() == 120, "Missing queries " + run);
        for (int i = 0; i < queries.size(); i++) {
            Point p = queries.get(i);
            require(p.index == i % counts.length, "Query order " + run);
            if (seq == 1 && i < counts.length) counts[p.index] = p.count;
            require(counts[p.index] == p.count, "Query count changed " + run + ", keyword " + p.index);
        }
        // The benchmark creates an instant event and commits it after the query returns.
        Point first = queries.get(1);
        Instant from = first.at.minusNanos(first.ns);
        int executions = 0, luceneExecutions = 0, allocations = 0, luceneAllocations = 0, withLoader = 0;
        for (var event : sampled) {
            if (event.getStartTime().isBefore(from) || event.getStartTime().isAfter(first.at)) continue;
            boolean execution = event.getEventType().getName().equals("jdk.ExecutionSample");
            var thread = execution ? event.getThread("sampledThread") : event.getThread();
            if (thread == null || thread.getJavaThreadId() != renderThread || event.getStackTrace() == null) continue;
            boolean lucene = false, loader = false;
            for (var frame : event.getStackTrace().getFrames()) {
                var m = frame.getMethod();
                String name = m.getType().getName() + "." + m.getName();
                if (name.endsWith("LuceneSearchStorage.getSearchResults")) lucene = true;
                if (name.endsWith("ModuleClassLoader.findClass")) loader = true;
            }
            if (execution) {
                executions++;
                if (lucene) luceneExecutions++;
            } else {
                allocations++;
                if (lucene) luceneAllocations++;
                if (lucene && loader) withLoader++;
            }
        }
        long gc = points.stream().filter(p -> p.kind.equals("gc") && p.at.toEpochMilli() >= start && p.at.isBefore(side))
            .mapToLong(Point::ns).sum();
        Point peak = ticks.stream().max(Comparator.comparingLong(Point::ns)).orElseThrow();
        long queryStart = query.toEpochMilli();
        var warm = queries.stream().filter(p -> p.index == 1).skip(1).toList();
        System.out.println(String.join(",",
            series, String.valueOf(seq), mode, run.getFileName().toString(),
            String.valueOf(opened - start), String.valueOf(end - start), String.valueOf(world.toEpochMilli() - start),
            counters(cpu, start, end, false),
            value(log, "budgeted filter published:.*?totalMs=(\\d+)"),
            value(log, "(?:flushMs|sealMs)=(\\d+)"), value(log, "slowestMs=(\\d+)"),
            String.format("%.1f", peak.ns / 1e6),
            counters(cpu, peak.at.minusNanos(peak.ns).toEpochMilli(), peak.at.toEpochMilli(), true),
            String.format("%.1f,%.2f,%.2f,%.1f,%d,%d", percentile(frames, 1), percentile(queries, .95),
                percentile(queries, 1), gc / 1e6, frames.size(), ticks.size()),
            String.format("%.2f,%.2f,%.2f,%d", queries.get(1).ns / 1e6, percentile(warm, .5),
                percentile(ready, .95), queryStart - end),
            counters(cpu, end, queryStart, false),
            counters(cpu, start, done.toEpochMilli(), false),
            String.format("%d,%d,%d,%d,%d", executions, luceneExecutions, allocations, luceneAllocations, withLoader)));
    }

    public static void main(String[] args) throws IOException {
        Locale.setDefault(Locale.ROOT);
        require(args.length >= 2, "Expected: series dir1 [dir2 ...]");
        int[] counts = new int[12];
        System.out.println("series,seq,mode,case,inventory,side,world,process,render,start,skew,filter,finish,slow,"
            + "maxTick,tickRender,tickSkew,peakFrame,query95,queryMax,gcPause,frameSamples,tickSamples,"
            + "firstIron,warmIron,readyFrame95,readyWall,readyProcess,readyRender,readyStartup,readySkew,"
            + "completeProcess,completeRender,completeStartup,completeSkew,"
            + "ironCpu,ironLuceneCpu,ironAlloc,ironLuceneAlloc,ironLuceneLoaderAlloc");
        for (int i = 1; i < args.length; i++) analyze(Path.of(args[i]), args[0], i, counts);
        System.err.println(args[0] + " counts per repetition: " + Arrays.toString(counts));
    }
}

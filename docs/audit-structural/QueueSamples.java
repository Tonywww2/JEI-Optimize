import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import jdk.jfr.consumer.*;

/** Read-only audit of startup samples. Do not turn sample counts into elapsed time. */
public class QueueSamples {
    private static final String QUEUE = "com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue";
    record Point(Instant time, long thread, int route) {}
    record Window(Instant start, Instant end, long thread, int route) {}
    static int route(RecordedEvent event) {
        if (event.getStackTrace() == null) return 0;
        int mask = 0;
        for (RecordedFrame frame : event.getStackTrace().getFrames()) {
            var m = frame.getMethod();
            if (m == null || !m.getType().getName().equals(QUEUE)) continue;
            if (m.getName().equals("drainFrame")) mask |= 1;
            if (m.getName().equals("drainForCurrentTick")) mask |= 2;
        }
        return mask;
    }

    static void audit(String pack) throws IOException {
        var batches = new ArrayList<Window>();
        var samples = new ArrayList<Point>();
        var milestones = new HashMap<String, Instant>();
        Instant lastCategory = Instant.MIN;
        try (var file = new RecordingFile(Path.of("build/nextgen", pack + "-after", "startup.jfr"))) {
            while (file.hasMoreEvents()) {
                RecordedEvent e = file.readEvent();
                switch (e.getEventType().getName()) {
                    case "jet.StartupMilestone" -> {
                        String key = e.getString("milestone");
                        if (("start".equals(key) || "sidebar".equals(key)) && milestones.put(key, e.getStartTime()) != null)
                            throw new IllegalArgumentException("Expected one startup per recording");
                    }
                    case "jet.StartupPhase" -> {
                        if ("extract".equals(e.getString("phase")))
                            batches.add(new Window(e.getStartTime(), e.getEndTime(), e.getThread().getJavaThreadId(), route(e)));
                        if ("registration".equals(e.getString("phase"))
                            && Objects.toString(e.getString("detail"), "").startsWith("Registering categories / ")
                            && lastCategory.isBefore(e.getEndTime())) lastCategory = e.getEndTime();
                    }
                    case "jdk.ExecutionSample" -> {
                        var t = e.getThread("sampledThread");
                        if (t != null) samples.add(new Point(e.getStartTime(), t.getJavaThreadId(), route(e)));
                    }
                }
            }
        }
        var start = Objects.requireNonNull(milestones.get("start"));
        var end = Objects.requireNonNull(milestones.get("sidebar"));
        batches.removeIf(w -> w.start.isBefore(start) || w.end.isAfter(end));
        batches.sort(Comparator.comparing(Window::start));
        int[] counts = new int[4];
        int[] events = new int[4];
        Instant prev = start;
        for (var w : batches) {
            if (w.start.isBefore(prev)) throw new IllegalStateException("Overlapping extract intervals");
            prev = w.end;
            events[w.route]++;
            for (var s : samples)
                if (w.thread == s.thread && !s.time.isBefore(w.start) && s.time.isBefore(w.end)) counts[s.route]++;
        }
        if (lastCategory.equals(Instant.MIN) || batches.isEmpty()) throw new IllegalStateException("Missing phases");
        System.out.printf(Locale.ROOT,"%s,%d,%d,%d,%d,%d,%d,%d,%d,%.3f%n", pack,batches.size(),
            events[1],events[2],Arrays.stream(counts).sum(), counts[1],counts[2],counts[0],counts[3],
            java.time.Duration.between(lastCategory, batches.get(0).start).toNanos()/1e6);
    }

    public static void main(String[] args) throws IOException {
        System.out.println("pack,extract_batches,batches_with_frame_stack,batches_with_tick_stack,extract_execution_samples,drainFrame,drainForCurrentTick,unknown,both,category_end_to_extract_start_ms");
        for (String pack : List.of("sdbf","atm9","atm11")) audit(pack);
    }
}

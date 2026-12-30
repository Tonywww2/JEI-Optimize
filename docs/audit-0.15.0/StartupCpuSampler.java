import com.sun.management.OperatingSystemMXBean;
import java.io.PrintWriter;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.nio.file.Files;
import java.nio.file.Path;

/** Development only. Reads CPU counters without transforming any class. One login per JVM. */
public final class StartupCpuSampler {
    public static void premain(String path, Instrumentation ignored) {
        long mainId = Thread.currentThread().getId();
        Thread sampler = new Thread(() -> sample(mainId, path), "jet-audit-sampler");
        sampler.setDaemon(true);
        sampler.start();
    }

    private static void sample(long mainId, String path) {
        ThreadMXBean threads = ManagementFactory.getThreadMXBean();
        var os = (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
        if (!threads.isThreadCpuTimeEnabled()) throw new IllegalStateException("Thread CPU time disabled");
        long startup = -1, prevCount = -1, startCpu = 0;
        try (var output = new PrintWriter(Files.newBufferedWriter(Path.of(path)))) {
            output.println("epochMs,processNs,mainNs,startNs,mainId,startId,mainName");
            while (true) {
                long count = threads.getTotalStartedThreadCount();
                if (startup < 0 && count != prevCount) {
                    prevCount = count;
                    for (var info : threads.getThreadInfo(threads.getAllThreadIds(), 0)) {
                        if (info != null && "justenoughthreads-start".equals(info.getThreadName())) {
                            startup = info.getThreadId();
                            break;
                        }
                    }
                }
                var main = threads.getThreadInfo(mainId, 0);
                if (main == null) break;
                if (startup > 0) startCpu = Math.max(startCpu, threads.getThreadCpuTime(startup));
                output.println(System.currentTimeMillis() + "," + os.getProcessCpuTime() + ","
                    + threads.getThreadCpuTime(mainId) + "," + startCpu + "," + mainId + "," + startup
                    + "," + main.getThreadName());
                output.flush();
                Thread.sleep(20);
            }
        } catch (Exception failure) {
            failure.printStackTrace();
        }
    }
}

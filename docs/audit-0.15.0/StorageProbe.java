import com.tonywww.jeioptimize.platform.index.client.DirectSearchStorages;
import com.sun.management.ThreadMXBean;
import mezz.jei.common.search.LuceneSearchStorage;

import java.lang.management.ManagementFactory;
import java.util.BitSet;
import java.util.Locale;

/** JDK 17. Compare single vs repeated refreshes on an isolated JEI 15.74 storage. */
public final class StorageProbe {
    private static final ThreadMXBean THREAD = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final com.sun.management.OperatingSystemMXBean PROCESS =
        (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();

    public static void main(String[] args) {
        Locale.setDefault(Locale.ROOT);
        if (!THREAD.isThreadCpuTimeEnabled() || !THREAD.isThreadAllocatedMemoryEnabled()) {
            throw new IllegalStateException("Enable thread CPU and allocation counters");
        }
        int count = Integer.parseInt(args[0]);
        String[] keys = new String[count];
        Integer[] values = new Integer[count];
        for (int i = 0; i < count; i++) {
            keys[i] = "pack_" + i % 73 + ":item_" + i + "_copper_矿石";
            values[i] = i;
        }
        System.out.println("phase,n,flushes,wall_ms,max_flush_ms,thread_cpu_ms,process_cpu_ms,thread_MiB,classes");
        if (args.length > 1) run("primer", new String[]{"prime"}, new Integer[]{0}, 1);
        run("first", keys, values, 1);
        run("second", keys, values, 1);
        for (int i = 0; i < (args.length > 1 ? 0 : 12); i++) {
            run(i < 4 ? "warmup" : "steady", keys, values, (i % 4 == 0 || i % 4 == 3) ? 1 : 4);
        }
    }

    private static void run(String phase, String[] keys, Integer[] ids, int parts) {
        LuceneSearchStorage<Integer> storage = new LuceneSearchStorage<>();
        long max = 0, wall = 0, thread = 0, process = 0, allocated = 0, classes = 0;
        var loader = ManagementFactory.getClassLoadingMXBean();
        for (int p = 0; p < parts; p++) {
            for (int j = p * keys.length / parts; j < (p + 1) * keys.length / parts; j++) {
                storage.put(keys[j], ids[j]);
            }
            long c0 = loader.getTotalLoadedClassCount();
            long a0 = THREAD.getCurrentThreadAllocatedBytes();
            long p0 = PROCESS.getProcessCpuTime();
            long t0 = THREAD.getCurrentThreadCpuTime();
            long w0 = System.nanoTime();
            DirectSearchStorages.flush(storage);
            long elapsed = System.nanoTime() - w0;
            thread += THREAD.getCurrentThreadCpuTime() - t0;
            process += PROCESS.getProcessCpuTime() - p0;
            allocated += THREAD.getCurrentThreadAllocatedBytes() - a0;
            classes += loader.getTotalLoadedClassCount() - c0;
            max = Math.max(max, elapsed);
            wall += elapsed;
        }
        System.out.printf("%s,%d,%d,%.3f,%.3f,%.3f,%.3f,%.3f,%d%n", phase, keys.length, parts,
            wall / 1e6, max / 1e6, thread / 1e6, process / 1e6, allocated / 1048576.0, classes);
        if (phase.equals("primer")) return;
        for (String token : new String[]{"item_36", "_copper", "矿石", "pack_18:", "absent"}) {
            BitSet expected = new BitSet(), actual = new BitSet();
            for (int j = 0; j < keys.length; j++) if (keys[j].contains(token)) expected.set(j);
            storage.getSearchResults(token, matches -> matches.forEach(actual::set));
            if (!expected.equals(actual)) throw new AssertionError(token);
        }
    }
}

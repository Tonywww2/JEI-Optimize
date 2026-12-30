import com.tonywww.jeioptimize.platform.index.client.DirectSearchStorages;
import com.sun.management.ThreadMXBean;
import mezz.jei.common.search.LuceneSearchStorage;

import java.lang.management.ManagementFactory;
import java.util.BitSet;
import java.util.Collection;
import java.util.Locale;
import java.util.function.Consumer;

/** One independent JVM per case. Use only a synthetic JEI storage, never the player's filter. */
public final class QueryProbe {
    private static final ThreadMXBean THREAD = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final String MISS = "notfound";
    private static final String HIT = "iron";

    private record Cost(String query, double wall, double cpu, double allocated, long loaded) {}

    public static void main(String[] args) {
        boolean prime = args.length == 1 && args[0].equals("prime");
        if (!THREAD.isThreadCpuTimeEnabled() || !THREAD.isThreadAllocatedMemoryEnabled()) {
            throw new IllegalStateException("Enable thread CPU and allocation counters");
        }
        LuceneSearchStorage<Integer> store = new LuceneSearchStorage<>();
        BitSet hits = new BitSet(), empty = new BitSet();
        for (int i = 0; i < 3944; i++) {
            String text = "pack_" + i % 73 + ":item_" + i + (i % 100 == 0 ? "_iron" : "_copper") + "_矿石";
            store.put(text, i);
            if (text.contains(HIT)) hits.set(i);
            if (text.contains(MISS)) throw new AssertionError("Miss is not empty");
        }
        DirectSearchStorages.flush(store);
        Cost primer = prime ? measure(store, MISS, empty) : null;
        Cost first = measure(store, HIT, hits);
        Cost repeated = measure(store, HIT, hits);
        System.out.println("phase,query,wall_ms,thread_cpu_ms,thread_KiB,classes");
        if (prime) print("primer", primer);
        print("first", first);
        print("repeated", repeated);
    }

    private static Cost measure(LuceneSearchStorage<Integer> store, String query, BitSet expected) {
        var loader = ManagementFactory.getClassLoadingMXBean();
        BitSet got = new BitSet();
        Consumer<Collection<Integer>> output = values -> values.forEach(got::set);
        long loaded = loader.getTotalLoadedClassCount();
        long bytes = THREAD.getCurrentThreadAllocatedBytes();
        long cpu = THREAD.getCurrentThreadCpuTime();
        long start = System.nanoTime();
        store.getSearchResults(query, output);
        long wall = System.nanoTime() - start;
        cpu = THREAD.getCurrentThreadCpuTime() - cpu;
        bytes = THREAD.getCurrentThreadAllocatedBytes() - bytes;
        loaded = loader.getTotalLoadedClassCount() - loaded;
        if (!got.equals(expected)) throw new AssertionError("Wrong search results for " + query);
        return new Cost(query, wall / 1e6, cpu / 1e6, bytes / 1024.0, loaded);
    }

    private static void print(String phase, Cost c) {
        System.out.printf(Locale.ROOT, "%s,%s,%.3f,%.3f,%.3f,%d%n",
            phase, c.query, c.wall, c.cpu, c.allocated, c.loaded);
    }
}

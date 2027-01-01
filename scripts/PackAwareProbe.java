import com.sun.management.ThreadMXBean;
import com.tonywww.jeioptimize.core.index.SearchFragments;
import com.tonywww.jeioptimize.core.recipe.RoleIngredients;
import com.tonywww.jeioptimize.core.snapshot.OrderedCandidateDirectory;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Random;
import java.util.function.Supplier;

/** Standalone JDK 17 check for pure transformations only. No game classes or game launch. */
public final class PackAwareProbe {
    private static final ThreadMXBean BEAN = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final long THREAD = Thread.currentThread().getId();
    private static volatile Object sink;
    private record Entry(Object key, int variation) {}

    private static void report(String title, Supplier<?>... variants) {
        int count = variants.length;
        for (int i = 0; i < (count == 3 ? 12 : 4); i++) {
            for (var variant : variants) sink = variant.get();
        }
        long[][] ns = new long[count][3];
        long[][] bytes = new long[count][3];
        for (int pass = 0; pass < 3; ++pass) {
            for (int i = 0; i < count; i++) {
                int which = (pass + i) % count;
                Supplier<?> f = variants[which];
                long base = BEAN.getThreadAllocatedBytes(THREAD);
                long t = System.nanoTime();
                for (int j = 0; j < 4; j++) sink = f.get();
                ns[which][pass] = (System.nanoTime() - t) / 4;
                bytes[which][pass] = (BEAN.getThreadAllocatedBytes(THREAD) - base) / 4;
            }
        }
        for (int i = 0; i < count; ++i) {
            Arrays.sort(ns[i]);
            Arrays.sort(bytes[i]);
            System.out.printf(Locale.ROOT, "%s %s wall=%.3fms allocated=%dB%n",
                title, i == 0 ? "reference" : i == 2 ? "cold-build" : "candidate", ns[i][1] / 1e6, bytes[i][1]);
        }
    }

    public static void main(String[] args) {
        // Each slot is read once, nulls do not enter the flattened role.
        List<List<Object>> slots = new ArrayList<>();
        for (int i = 0; i < 9; ++i) slots.add(Arrays.asList(new Object(), null, new Object()));
        Supplier<List<Object>> old = () -> slots.stream().flatMap(List::stream).filter(Objects::nonNull).toList();
        Supplier<List<Object>> compact = () -> RoleIngredients.collect(slots, slot -> slot);
        if (!old.get().equals(compact.get())) throw new AssertionError("role order");
        report("10000-role-lists", () -> many(old), () -> many(compact));

        long[] ranks = new long[28_357];
        var random = new Random(17);
        for (int i = 0; i < ranks.length; i++) ranks[i] = (long)random.nextInt(4096) << 32 | i;
        int[] previous = SearchFragments.sort(ranks.clone(), null).positions();
        long[] expected = ranks.clone();
        Arrays.sort(expected);
        if (!Arrays.equals(expected, SearchFragments.sort(ranks.clone(), previous).keys())) {
            throw new AssertionError("rank order");
        }
        report("28357-order-no-io", () -> {
            var a = ranks.clone();
            Arrays.sort(a);
            return a;
        }, () -> SearchFragments.sort(ranks.clone(), previous).keys());

        // A conservative break-even check. No lazy NBT copies and only seven cheap rules.
        var items = new ArrayList<Entry>();
        Object[] keys = new Object[13000];
        Arrays.setAll(keys, i -> new Object());
        for (int i = 0; i < 26_653; ++i) items.add(new Entry(keys[i % keys.length], i % 3));
        var directory = new OrderedCandidateDirectory<>(items, Entry::key);
        Supplier<List<Entry>> scan = () -> matches(items, keys, null);
        Supplier<List<Entry>> rebound = () -> matches(items, keys, directory.afterRemovals(items));
        if (!scan.get().equals(rebound.get())) throw new AssertionError("candidate order");
        // Rotate all three paths against the same baseline to avoid measuring two different JIT states.
        Supplier<List<Entry>> cold = () -> matches(items, keys, new OrderedCandidateDirectory<>(items, Entry::key));
        if (!scan.get().equals(cold.get())) throw new AssertionError("cold build order");
        report("7-predicates", scan, rebound, cold);
    }

    private static Object many(Supplier<?> f) {
        Object[] result = new Object[10000];
        for (int i = 0; i < result.length; i++) result[i] = f.get();
        return result;
    }

    private static List<Entry> matches(List<Entry> items, Object[] keys, OrderedCandidateDirectory<Object, Entry> directory) {
        var result = new ArrayList<Entry>();
        for (int j = 0; j < 7; j++) {
            Object key = keys[j * 73];
            for (Entry row : directory == null ? items : directory.select(key)) {
                if (row.key() == key && row.variation() != 0) result.add(row);
            }
        }
        return result;
    }
}

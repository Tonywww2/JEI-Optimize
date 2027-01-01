package com.tonywww.jeioptimize.core.recipe.client;

import com.tonywww.jeioptimize.compat.gtceu.GtceuRecipeRegistrationBatcher;
import com.tonywww.jeioptimize.platform.index.client.SharedTextStorage;
import com.sun.management.ThreadMXBean;
import mezz.jei.core.search.ISearchStorage;
import mezz.jei.core.search.suffixtree.GeneralizedSuffixTree;
import mezz.jei.library.recipes.collect.IngredientToRecipesMap;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/** Small isolated probe. Run in separate JVMs against the two Forge jars and JEI 15.20.0.116. */
public final class JeiRegistrationProbe {
    private static final ThreadMXBean BEAN = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final long THREAD = Thread.currentThread().getId();
    private static final int KEYS = 32_768;
    private static final List<Collection<Object>> INPUTS = new ArrayList<>();
    private static final LinkedHashSet<Integer> BATCH = new LinkedHashSet<>();
    private static final List<Object> RECIPES = new ArrayList<>();
    private static volatile Object sink;

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        // Each group shares an initial sequence. The final pass forks most of the lists.
        for (int i = 0; i < 55_936; ++i) BATCH.add(i);
        for (int i = 0; i < KEYS; i++) {
            RECIPES.add(new Object());
            List<Object> input = new ArrayList<>();
            input.add(i);
            if (i < KEYS / 4) {
                for (int k = 0; k < 20; ++k) input.add((i & ~15) + k % 16);
            }
            INPUTS.add(input);
        }
        var ref = new IngredientToRecipesMap<Object>();
        for (int i = 0; i < INPUTS.size(); i++) ref.add(RECIPES.get(i), INPUTS.get(i));
        var index = build(false);
        verify(ref, index);
        ref.compact();
        index.compact();
        verify(ref, index);
        var extra = List.<Object>of(1, 1, KEYS, KEYS + 1);
        ref.add(RECIPES.get(0), extra);
        index.addLegacy(RECIPES.get(0), extra);
        verify(ref, index);
        if (batches() != BATCH.size()) throw new AssertionError("batch size");
        System.out.println("identity, duplicates, order, compact, late append and batch order OK");
        measure("list-write", () -> build(false));
        // JEI 15.20 RecipeMap passes a HashSet per recipe. Replay that exact collection shape too.
        INPUTS.replaceAll(HashSet::new);
        measure("set-write", () -> build(false));
        measure("set-write+compact", () -> build(true));
        measure("ordered-batches", JeiRegistrationProbe::batches);
        checkNames(Files.readAllLines(Path.of(args[0])));
    }

    private static SharedRecipeIndex<Object> build(boolean compact) {
        var index = new SharedRecipeIndex<Object>(true);
        for (int i = 0; i < INPUTS.size(); i++) index.addLegacy(RECIPES.get(i), INPUTS.get(i));
        if (compact) index.compact();
        return index;
    }

    private static void verify(IngredientToRecipesMap<Object> ref, SharedRecipeIndex<Object> index) {
        for (int i = 0; i <= KEYS + 2; ++i) {
            var left = ref.get(i);
            var right = index.get(null, i);
            if (left.size() != right.size()) throw new AssertionError("length " + i);
            for (int j = 0; j < left.size(); ++j) {
                if (left.get(j) != right.get(j)) throw new AssertionError("identity " + i + "/" + j);
            }
        }
    }

    private static int batches() {
        var next = new int[1];
        GtceuRecipeRegistrationBatcher.forEachBatch(GtceuRecipeRegistrationBatcher.prepare(BATCH), batch -> {
            for (int recipe : batch) if (next[0]++ != recipe) throw new AssertionError("order");
        });
        return next[0];
    }

    private static long cpu() { return BEAN.getCurrentThreadCpuTime(); }
    private static long allocated() { return BEAN.getThreadAllocatedBytes(THREAD); }

    private static void measure(String phase, Supplier<Object> task) {
        // Short identical warmup and three samples. Use allocation counters to separate work from scheduling.
        for (int n = 0; n < 8; ++n) sink = task.get();
        var wall = new long[3];
        var cpu = new long[3];
        var bytes = new long[3];
        int repeats = phase.equals("ordered-batches") ? 96 : 8;
        for (int n = 0; n < 3; ++n) {
            long b = allocated(), c = cpu(), w = System.nanoTime();
            for (int i = 0; i < repeats; ++i) sink = task.get();
            wall[n] = (System.nanoTime() - w) / repeats;
            cpu[n] = (cpu() - c) / repeats;
            bytes[n] = (allocated() - b) / repeats;
        }
        Arrays.sort(wall);
        Arrays.sort(cpu);
        Arrays.sort(bytes);
        System.out.printf("%s wall=%.3fms cpu=%.3fms allocated=%d bytes%n",
            phase, wall[1] / 1e6, cpu[1] / 1e6, bytes[1]);
    }

    private static void checkNames(List<String> names) throws Exception {
        ISearchStorage<Integer> tree = new GeneralizedSuffixTree<>();
        Method reserve = null;
        try {
            reserve = SharedTextStorage.class.getDeclaredMethod("reserve", String.class);
            reserve.setAccessible(true);
        } catch (NoSuchMethodException baseline) {
            // The frozen jar installs JEI's own name tree.
        }
        long[] lateWall = new long[3], totalWall = new long[3], alloc = new long[3];
        // Compare the whole tree and the portion still due after registration separately.
        for (int pass = -1; pass < 3; ++pass) {
            long bytes = allocated();
            long start = System.nanoTime();
            tree = new GeneralizedSuffixTree<>();
            if (reserve != null) {
                tree = new SharedTextStorage<>(tree);
                reserve.invoke(tree, "not-a-live-iron-candidate");
                for (int i = 0; i < Math.min(names.size(), 4096); ++i) reserve.invoke(tree, names.get(i));
            }
            long late = System.nanoTime();
            for (int i = 0; i < names.size(); ++i) tree.put(names.get(i), i);
            long end = System.nanoTime();
            if (pass >= 0) {
                lateWall[pass] = end - late;
                totalWall[pass] = end - start;
                alloc[pass] = allocated() - bytes;
            }
        }
        Arrays.sort(lateWall);
        Arrays.sort(totalWall);
        Arrays.sort(alloc);
        System.out.printf("names late=%.3fms total=%.3fms allocated=%d bytes%n",
            lateWall[1] / 1e6, totalWall[1] / 1e6, alloc[1]);
        var all = new BitSet();
        tree.getAllElements(found -> found.forEach(all::set));
        if (all.cardinality() != names.size()) throw new AssertionError("enumeration");
        for (String q : List.of("iron", "iron ingot", "plate", "ingot", "diamond", "not-a-live-iron-candidate")) {
            var expected = new BitSet();
            for (int i = 0; i < names.size(); ++i) if (names.get(i).contains(q)) expected.set(i);
            var actual = new BitSet();
            tree.getSearchResults(q, found -> found.forEach(actual::set));
            if (!actual.equals(expected)) throw new AssertionError("name lookup " + q);
            System.out.printf("nameIndex query=%s hits=%d fingerprint=%08x%n", q, actual.cardinality(), actual.hashCode());
        }
    }
}

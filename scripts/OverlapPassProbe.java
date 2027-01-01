package com.tonywww.jeioptimize.platform.index.client;

import com.tonywww.jeioptimize.core.recipe.TemporaryRecipeUids;
import com.tonywww.jeioptimize.platform.compat.kubejs.ItemIdPattern;
import dev.vfyjxf.phonin.MatchMode;
import dev.vfyjxf.phonin.PhonInEngine;
import dev.vfyjxf.phonin.search.TreeSearcher;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import mezz.jei.api.search.ISearchStorage;
import mezz.jei.common.search.BakedSubstringIndexBuilder;

import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/** Small same-input checks. Standalone library classes only. No Minecraft entry point. */
public final class OverlapPassProbe {
    private static final com.sun.management.ThreadMXBean BEAN =
        (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static volatile Object sink;

    private record Id(String namespace, String path) {}
    private record Result(long wall, long caller, long allocations, Object value) {}
    private interface Trial { Result run(boolean after); }

    private static void compare(String label, Trial trial) {
        Result[][] rows = new Result[2][3];
        for (int pass = -2; pass < 3; pass++) {
            boolean order = (pass & 1) == 0;
            Result a = trial.run(order), b = trial.run(!order);
            if (!a.value.equals(b.value)) throw new AssertionError(label + " results changed");
            if (pass >= 0) {
                rows[order ? 1 : 0][pass] = a;
                rows[order ? 0 : 1][pass] = b;
            }
        }
        for (int arm = 0; arm < 2; arm++) {
            System.out.printf(Locale.ROOT, "%s %s wall=%.3fms caller=%.3fms callerAllocated=%dB%n",
                label, arm == 0 ? "reference" : "candidate",
                Arrays.stream(rows[arm]).mapToLong(Result::wall).sorted().toArray()[1] / 1e6,
                Arrays.stream(rows[arm]).mapToLong(Result::caller).sorted().toArray()[1] / 1e6,
                Arrays.stream(rows[arm]).mapToLong(Result::allocations).sorted().toArray()[1]);
        }
    }

    public static void main(String[] args) throws Exception {
        List<String> names = Files.readAllLines(Path.of(args[0]));
        String[] colors = {"red", "orange", "yellow", "blue", "black", "white", "green", "cyan",
            "light_blue", "lime", "brown", "purple", "gray", "light_gray", "magenta", "pink"};
        List<Pattern> filters = Arrays.stream(colors).map(c -> Pattern.compile("refinedstorage:" + c + "_.*")).toList();
        var ids = new ArrayList<Id>();
        for (int i = 0; i < 10000; i++) ids.add(new Id(i % 31 == 0 ? "refinedstorage" : "other",
            colors[i % colors.length] + "_item_" + i));
        try {
            compare("16-patterns-10000-ids", after -> {
                long bytes = BEAN.getCurrentThreadAllocatedBytes(), start = System.nanoTime();
                List<Id> matches = new ArrayList<>();
                for (var p : filters) {
                    var rule = after ? ItemIdPattern.parse(p) : null;
                    for (var id : ids) {
                        if (rule != null && !rule.possible(id.namespace, id.path)) continue;
                        if (p.matcher(id.namespace + ":" + id.path).find()) matches.add(id);
                    }
                }
                long elapsed = System.nanoTime() - start;
                return new Result(elapsed, elapsed, BEAN.getCurrentThreadAllocatedBytes() - bytes, matches);
            });
            compare("10000-temporary-rows", after -> {
                long bytes = BEAN.getCurrentThreadAllocatedBytes(), start = System.nanoTime();
                long[] sum = {0};
                for (int i = 0; i < 10000; i++) {
                    Map<Object,Object> map = after ? new TemporaryRecipeUids() : new Object2ObjectOpenHashMap<>();
                    String k = names.get(i % names.size());
                    map.getOrDefault(k, null);
                    map.put(k, Boolean.TRUE);
                    if (i % 4 == 0) map.put(names.get((i + 1) % names.size()), Boolean.TRUE);
                    map.forEach((key, value) -> sum[0] = sum[0] * 31 + key.hashCode());
                    sink = map;
                }
                long elapsed = System.nanoTime() - start;
                return new Result(elapsed, elapsed, BEAN.getCurrentThreadAllocatedBytes() - bytes, sum[0]);
            });
            compare("native-seal-" + names.size(), after -> nativeSeal(names, after));
            var engine = PhonInEngine.createMandarin();
            var sample = new ArrayList<>(names.subList(0, 2048));
            sample.addAll(List.of("铁锭", "铁锭", "铁板", "钻石", "金锭"));
            compare("jec-put-" + sample.size(), after -> jec(engine, sample, after));
        } finally {
            WORKER.shutdownNow();
        }
    }

    @SuppressWarnings("unchecked")
    private static Result nativeSeal(List<String> names, boolean after) {
        var capture = DeferredNativeSearchStorage.capture(() -> (ISearchStorage<Object>)
            DeferredNativeSearchStorage.defer(new BakedSubstringIndexBuilder<>()));
        var handle = capture.storages().get(0);
        for (String name : names) capture.value().put(name, name);
        long bytes = BEAN.getCurrentThreadAllocatedBytes(), start = System.nanoTime(), wait = 0;
        if (after) {
            var ticket = handle.detach();
            var task = CompletableFuture.supplyAsync(ticket::seal, WORKER);
            long beforeWait = System.nanoTime();
            var ready = task.join(); // Test harness only. Real publication resumes on a later tick.
            wait = System.nanoTime() - beforeWait;
            handle.install(ready);
        } else capture.finish();
        long elapsed = System.nanoTime() - start;
        bytes = BEAN.getCurrentThreadAllocatedBytes() - bytes;
        List<Object> results = new ArrayList<>();
        for (var key : List.of("iron", "ingot", "plate")) capture.value().getSearchResults(key, results::addAll);
        return new Result(elapsed, elapsed - wait, bytes, results);
    }

    @SuppressWarnings("unchecked")
    private static Result jec(PhonInEngine engine, List<String> sample, boolean after) {
        var tree = new TreeSearcher<Object>(engine, MatchMode.CONTAINS);
        List<CompletableFuture<Void>> jobs = new ArrayList<>();
        long bytes = BEAN.getCurrentThreadAllocatedBytes(), start = System.nanoTime(), wait = 0;
        if (after) {
            var writer = new JecTreeWriter(r -> {
                var task = CompletableFuture.runAsync(r, WORKER);
                jobs.add(task);
                return task;
            }, () -> true);
            var route = writer.attach(tree, new TreeSearcher<>(engine, MatchMode.CONTAINS),
                (t, k, v) -> ((TreeSearcher<Object>) t).put(k, v));
            writer.begin();
            for (int i = 0; i < sample.size(); i++) {
                if (!writer.canCapture() || route.write(sample.get(i), i) != null) throw new AssertionError();
            }
            writer.end();
            while (!writer.finish()) {
                long beforeWait = System.nanoTime();
                jobs.get(jobs.size() - 1).join();
                wait += System.nanoTime() - beforeWait;
            }
            if (route.read() == tree) throw new AssertionError(writer.summary());
            tree = (TreeSearcher<Object>) route.read();
        } else {
            for (int i = 0; i < sample.size(); i++) tree.put(sample.get(i), i);
        }
        long elapsed = System.nanoTime() - start;
        bytes = BEAN.getCurrentThreadAllocatedBytes() - bytes;
        List<List<Object>> answers = new ArrayList<>();
        for (var q : List.of("iron", "铁", "铁锭", "tieding", "td", "石", "zs", "missing"))
            answers.add(tree.search(q));
        if (answers.get(2).size() != 2) throw new AssertionError("Chinese duplicate");
        return new Result(elapsed, elapsed - wait, bytes, answers);
    }
}

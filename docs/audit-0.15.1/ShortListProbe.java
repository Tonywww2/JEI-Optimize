import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.function.ObjIntConsumer;

/**
 * JDK 17. Hands the strings of many small lists to a sink with the plain loop, with a 0/1/2 template, and from a flat
 * array as the hand-written limit. Arguments: elements, cold variant (optional).
 */
public final class ShortListProbe {
    private static final int PREFIXES = 8;
    private static final String[] VARIANTS = {"loop", "template", "flat"};
    private static long sum;

    public static void main(String[] args) {
        int size = Integer.parseInt(args[0]) * PREFIXES;
        List<Collection<String>> lists = new ArrayList<>(size);
        List<String> flat = new ArrayList<>();
        int[] ends = new int[size];
        Random random = new Random(3);
        for (int i = 0; i < size; i++) {
            int kind = random.nextInt(20);
            String a = "a" + random.nextInt(5000);
            String b = "b" + random.nextInt(5000);
            Collection<String> list = kind < 7 ? List.of() : kind < 14 ? List.of(a) : kind < 16 ? List.of(a, b)
                : kind < 18 ? new ArrayList<>(List.of(a, b, "c")) : Set.of(a, b);
            lists.add(list);
            flat.addAll(list);
            ends[i] = flat.size();
        }
        String[] texts = flat.toArray(String[]::new);
        // Two sinks keep the call from being bound to a single class, as in JEI with several storages.
        ObjIntConsumer<String> first = (text, id) -> sum += text.length() + id;
        ObjIntConsumer<String> second = (text, id) -> sum ^= text.length() * 31L + id;
        if (args.length > 1) {
            long start = System.nanoTime();
            run(args[1], lists, texts, ends, first, second);
            System.out.printf("%.3f%n", (System.nanoTime() - start) / 1e6);
            return;
        }
        long[][] times = new long[3][25];
        for (int round = -15; round < 25; round++) {
            for (int turn = 0; turn < 3; turn++) {
                int variant = Math.floorMod(round + turn, 3);
                long start = System.nanoTime();
                run(VARIANTS[variant], lists, texts, ends, first, second);
                if (round >= 0) {
                    times[variant][round] = System.nanoTime() - start;
                }
            }
        }
        System.out.println("lists,variant,median_ms,min_ms,ns_per_list");
        for (int variant = 0; variant < 3; variant++) {
            Arrays.sort(times[variant]);
            System.out.printf("%d,%s,%.3f,%.3f,%.2f%n", size, VARIANTS[variant], times[variant][12] / 1e6, times[variant][0] / 1e6,
                times[variant][12] / (double) size);
        }
        if (sum == 42) {
            System.out.println(sum);
        }
    }

    private static void run(String variant, List<Collection<String>> lists, String[] texts, int[] ends,
        ObjIntConsumer<String> first, ObjIntConsumer<String> second) {
        int start = 0;
        for (int i = 0; i < ends.length; i++) {
            ObjIntConsumer<String> sink = (i & 3) == 0 ? first : second;
            switch (variant) {
                case "loop" -> loop(lists.get(i), i, sink);
                case "template" -> template(lists.get(i), i, sink);
                default -> {
                    for (int text = start; text < ends[i]; text++) {
                        sink.accept(texts[text], i);
                    }
                    start = ends[i];
                }
            }
        }
    }

    private static void loop(Collection<String> strings, int id, ObjIntConsumer<String> sink) {
        for (String text : strings) {
            sink.accept(text, id);
        }
    }

    private static void template(Collection<String> strings, int id, ObjIntConsumer<String> sink) {
        if (strings instanceof List<String> list) {
            switch (list.size()) {
                case 0 -> {
                    return;
                }
                case 1 -> {
                    sink.accept(list.get(0), id);
                    return;
                }
                case 2 -> {
                    sink.accept(list.get(0), id);
                    sink.accept(list.get(1), id);
                    return;
                }
                default -> {
                }
            }
        }
        loop(strings, id, sink);
    }
}

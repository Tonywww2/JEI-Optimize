import com.tonywww.jeioptimize.platform.index.client.TooltipSearchBackend;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * JDK 17. Replays one list of final tooltip texts into JEI's own suffix tree with and without text sharing.
 * Arguments: corpus file, legacy|modern, cold|warm, link count, duplicate ratios.
 * Wall time is used because Windows advances thread CPU time in steps of 15.6 ms.
 */
public final class TextDedupProbe {
    private static final int WARM_ROUNDS = 31;

    public static void main(String[] args) throws Exception {
        Locale.setDefault(Locale.ROOT);
        List<String> corpus = Files.readAllLines(Path.of(args[0]));
        boolean modern = args[1].equals("modern");
        int links = Integer.parseInt(args[3]);
        if (args[2].equals("cold")) {
            // One build in a fresh process. The last argument picks the variant.
            Links input = new Links(corpus, links, Double.parseDouble(args[4]));
            boolean share = args[5].equals("shared");
            System.out.printf("%.3f%n", build(modern, share, input, new TooltipSearchBackend[1]) / 1e6);
            return;
        }
        System.out.println("links,texts,ratio,native_ms,shared_ms,native_min,shared_min,native_MiB,shared_MiB,"
            + "native_query_us,shared_query_us,query_hits");
        for (int i = 4; i < args.length; i++) {
            warm(modern, new Links(corpus, links, Double.parseDouble(args[i])));
        }
    }

    private static void warm(boolean modern, Links input) throws Exception {
        long[][] times = new long[2][WARM_ROUNDS];
        TooltipSearchBackend[] built = new TooltipSearchBackend[2];
        long[] retained = {retained(modern, false, input), retained(modern, true, input)};
        for (int round = -5; round < WARM_ROUNDS; round++) {
            for (int turn = 0; turn < 2; turn++) {
                int variant = (round + turn) & 1;
                built[variant] = null;
                TooltipSearchBackend[] result = new TooltipSearchBackend[1];
                long elapsed = build(modern, variant == 1, input, result);
                built[variant] = result[0];
                if (round >= 0) {
                    times[variant][round] = elapsed;
                }
            }
        }
        String[] tokens = tokens(input);
        double[][] queries = new double[2][11];
        long hits = 0;
        for (int round = -10; round < 11; round++) {
            for (int turn = 0; turn < 2; turn++) {
                int variant = (round + turn) & 1;
                long found = 0;
                long start = System.nanoTime();
                for (String token : tokens) {
                    found += built[variant].search(token).cardinality();
                }
                long elapsed = System.nanoTime() - start;
                if (round >= 0) {
                    queries[variant][round] = elapsed / 1e3 / tokens.length;
                }
                hits = found;
            }
        }
        for (String token : tokens) {
            BitSet expected = built[0].search(token);
            if (!expected.equals(built[1].search(token))) {
                throw new AssertionError("Results differ for " + token);
            }
        }
        for (long[] row : times) {
            Arrays.sort(row);
        }
        for (double[] row : queries) {
            Arrays.sort(row);
        }
        System.out.printf("%d,%d,%.4f,%.3f,%.3f,%.3f,%.3f,%.2f,%.2f,%.2f,%.2f,%d%n", input.texts.length, input.unique,
            1 - input.unique / (double) input.texts.length, times[0][WARM_ROUNDS / 2] / 1e6, times[1][WARM_ROUNDS / 2] / 1e6,
            times[0][0] / 1e6, times[1][0] / 1e6, retained[0] / 1048576.0, retained[1] / 1048576.0,
            queries[0][5], queries[1][5], hits / tokens.length);
    }

    private static long retained(boolean modern, boolean share, Links input) throws Exception {
        TooltipSearchBackend[] result = new TooltipSearchBackend[1];
        build(modern, share, input, result);
        long with = used();
        result[0] = null;
        return with - used();
    }

    private static long build(boolean modern, boolean share, Links input, TooltipSearchBackend[] result) throws Exception {
        System.setProperty("jet.tooltipTextDedup", Boolean.toString(share));
        long start = System.nanoTime();
        TooltipSearchBackend backend = new TooltipSearchBackend(modern);
        for (int link = 0; link < input.texts.length; link++) {
            backend.put(input.texts[link], link >> 1);
        }
        backend.freeze();
        long elapsed = System.nanoTime() - start;
        result[0] = backend;
        return elapsed;
    }

    private static String[] tokens(Links input) {
        Random random = new Random(11);
        String[] tokens = new String[200];
        for (int i = 0; i < tokens.length; i++) {
            String text = input.texts[random.nextInt(input.texts.length)];
            int length = Math.min(text.length(), 1 + i % 5);
            int start = random.nextInt(text.length() - length + 1);
            tokens[i] = text.substring(start, start + length);
        }
        return tokens;
    }

    private static long used() {
        // The serial collector compacts fully only on every fourth full collection.
        for (int i = 0; i < 4; i++) {
            System.gc();
        }
        return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
    }

    /** Every distinct text occurs once, the remaining links repeat a few texts far more often than the others. */
    private static final class Links {
        private final String[] texts;
        private final int unique;

        private Links(List<String> corpus, int links, double ratio) {
            unique = (int) Math.round(links * (1 - ratio));
            if (unique > corpus.size()) {
                throw new IllegalArgumentException("The corpus has only " + corpus.size() + " texts");
            }
            texts = new String[links];
            Random random = new Random(42);
            for (int link = 0; link < links; link++) {
                int source = link < unique ? link : (int) (unique * Math.pow(random.nextDouble(), 3));
                // JEI hands over a fresh string for every element, so no hash is cached.
                texts[link] = new String(corpus.get(source).toCharArray());
            }
            for (int link = links - 1; link > 0; link--) {
                int other = random.nextInt(link + 1);
                String swap = texts[link];
                texts[link] = texts[other];
                texts[other] = swap;
            }
        }
    }
}

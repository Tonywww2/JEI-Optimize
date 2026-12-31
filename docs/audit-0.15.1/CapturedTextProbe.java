import com.tonywww.jeioptimize.platform.index.client.SharedTextStorage;
import mezz.jei.core.search.ISearchStorage;
import mezz.jei.core.search.suffixtree.GeneralizedSuffixTree;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * JDK 17, JEI 15.20. Replays the texts one client really wrote into one prefix, as lines of element number, tab and
 * text, into the storage JEI uses there and into SharedTextStorage. Arguments: file, warm | cold tree|shared.
 * Optional: -Drounds=<timed rounds>, -Dtokens=<comma separated queries to check besides 400 random ones>.
 * Run with -XX:+UseSerialGC -XX:MarkSweepAlwaysCompactCount=1, or the memory figures include garbage.
 */
public final class CapturedTextProbe {
    private static final int ROUNDS = Integer.getInteger("rounds", 31);
    private static Object[] elements;
    private static String[] texts;

    public static void main(String[] args) throws Exception {
        List<String> lines = Files.readAllLines(Path.of(args[0]));
        elements = new Object[lines.size()];
        texts = new String[lines.size()];
        Object[] known = new Object[lines.size()];
        for (int i = 0; i < texts.length; i++) {
            int tab = lines.get(i).indexOf('\t');
            int element = Integer.parseInt(lines.get(i).substring(0, tab));
            elements[i] = known[element] == null ? known[element] = new Object() : known[element];
            texts[i] = new String(lines.get(i).substring(tab + 1).toCharArray());
        }
        if (args[1].equals("cold")) {
            ISearchStorage<Object> storage = create(args[2].equals("shared"));
            long start = System.nanoTime();
            fill(storage);
            System.out.printf("%.3f%n", (System.nanoTime() - start) / 1e6);
            return;
        }
        double[][] writes = new double[2][ROUNDS];
        double[][] queries = new double[2][ROUNDS];
        ISearchStorage<?>[] built = new ISearchStorage<?>[2];
        String[] tokens = tokens();
        for (int round = -(ROUNDS / 2); round < ROUNDS; round++) {
            for (int turn = 0; turn < 2; turn++) {
                int variant = round + turn & 1;
                ISearchStorage<Object> storage = create(variant == 1);
                long start = System.nanoTime();
                fill(storage);
                long written = System.nanoTime();
                long hits = 0;
                for (String token : tokens) {
                    hits += search(storage, token).size();
                }
                long done = System.nanoTime();
                if (round >= 0) {
                    writes[variant][round] = (written - start) / 1e6;
                    queries[variant][round] = (done - written) / 1e3 / tokens.length;
                }
                built[variant] = hits < 0 ? null : storage;
            }
        }
        for (String token : tokens) {
            if (!search(built[0], token).equals(search(built[1], token))) {
                throw new AssertionError("Results differ for " + token);
            }
        }
        Arrays.fill(built, null);
        used();
        System.out.println("storage,writes,median_ms,min_ms,query_us,retained_MiB");
        for (int variant = 0; variant < 2; variant++) {
            Arrays.sort(writes[variant]);
            Arrays.sort(queries[variant]);
            System.out.printf("%s,%d,%.3f,%.3f,%.2f,%.2f%n", variant == 1 ? "shared" : "tree", texts.length,
                writes[variant][ROUNDS / 2], writes[variant][0], queries[variant][ROUNDS / 2], retained(variant == 1));
        }
        System.out.println("queries compared: " + tokens.length);
    }

    private static double retained(boolean shared) {
        long without = used();
        ISearchStorage<Object> storage = create(shared);
        fill(storage);
        long with = used();
        if (storage.statistics() == null) {
            throw new AssertionError();
        }
        return (with - without) / 1048576.0;
    }

    private static ISearchStorage<Object> create(boolean shared) {
        return shared ? new SharedTextStorage<>(new GeneralizedSuffixTree<>()) : new GeneralizedSuffixTree<>();
    }

    private static void fill(ISearchStorage<Object> storage) {
        for (int i = 0; i < texts.length; i++) {
            storage.put(texts[i], elements[i]);
        }
    }

    private static Set<Object> search(ISearchStorage<?> storage, String token) {
        Set<Object> results = Collections.newSetFromMap(new IdentityHashMap<>());
        storage.getSearchResults(token, results::addAll);
        return results;
    }

    private static String[] tokens() {
        Random random = new Random(11);
        String[] fixed = System.getProperty("tokens", "").isEmpty() ? new String[0] : System.getProperty("tokens").split(",");
        String[] tokens = Arrays.copyOf(fixed, fixed.length + 400);
        for (int i = fixed.length; i < tokens.length; i++) {
            String text = texts[random.nextInt(texts.length)];
            int length = Math.min(text.length(), 1 + i % 6);
            int start = random.nextInt(text.length() - length + 1);
            tokens[i] = text.isEmpty() ? "x" : text.substring(start, start + length);
        }
        return tokens;
    }

    private static long used() {
        System.gc();
        return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
    }
}

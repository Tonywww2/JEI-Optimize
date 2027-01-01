package com.tonywww.jeioptimize.core.index;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Pattern;

/** Offline proof of the pure transforms. No JEI, game object, or persistent test file is required. */
public final class TooltipSearchFragmentsTest {
    private TooltipSearchFragmentsTest() {}

    public static void main(String[] args) throws Exception {
        lines();
        int size = SearchFragments.MIN_ROWS + 17;
        long[] input = new long[size];
        Random random = new Random(29L);
        for (int i = 0; i < size; i++) {
            input[i] = ((long) (random.nextInt(72) - 40) << 32) | i;
        }
        int[] saved = verify(input, null, 0).positions();
        verify(input, saved, size);
        int[] bad = saved.clone();
        bad[1] = bad[0];
        verify(input, bad, 0);
        bad[1] = -1;
        verify(input, bad, 0);
        bad[1] = size;
        verify(input, bad, 0);
        // A valid permutation with an inversion inside one page must not be trusted as a whole.
        int right = SearchFragments.PAGE + 17;
        int left = right - 1;
        bad = saved.clone();
        bad[left] = saved[right];
        bad[right] = saved[left];
        verify(input, bad, size - SearchFragments.PAGE);
        long[] changed = input.clone();
        changed[saved[left]] = ((long) Integer.MAX_VALUE << 32) | saved[left];
        verify(changed, saved, size - SearchFragments.PAGE);
        long[] appended = Arrays.copyOf(input, size + 1);
        appended[size] = ((long) Integer.MIN_VALUE << 32) | size;
        verify(appended, saved, size);
        verify(Arrays.copyOf(input, size - 10), saved, -1);
        files(saved);
    }

    private static SearchFragments.Order verify(long[] input, int[] previous, int reused) {
        long[] expected = input.clone();
        Arrays.sort(expected);
        var actual = SearchFragments.sort(input.clone(), previous);
        check(Arrays.equals(expected, actual.keys()), "order, stable ties and multiplicity");
        check(reused < 0 || actual.reused() == reused, "unexpected reuse " + actual.reused());
        return actual;
    }

    private static void files(int[] positions) throws Exception {
        Path directory = Files.createTempDirectory("jet-order-");
        Path file = directory.resolve("search-order.bin");
        try {
            check(SearchFragmentFile.read(directory) == null, "cold start");
            check("missing".equals(SearchFragmentFile.inspect(directory).status()), "miss distinguished from corruption");
            check(SearchFragmentFile.write(directory, 17, positions, () -> true), "save checked proposal");
            var restored = SearchFragmentFile.read(directory);
            check(restored != null && restored.context() == 17 && Arrays.equals(restored.positions(), positions),
                "restore all positions");
            check(!SearchFragmentFile.write(directory, 18, positions, () -> false), "cancel stale write");
            check(SearchFragmentFile.read(directory).context() == 17, "keep previous slot");
            var visits = new java.util.concurrent.atomic.AtomicInteger();
            check(!SearchFragmentFile.write(directory, 19, positions, () -> visits.incrementAndGet() < 3),
                "generation cancelled between encoding and commit");
            check(SearchFragmentFile.read(directory).context() == 17, "cancel before rename");
            check(!Files.exists(directory.resolve("search-order.pending")), "pending write discarded");
            check("ready".equals(SearchFragmentFile.inspect(directory).status()), "valid read");
            byte[] bytes = Files.readAllBytes(file);
            bytes[13] ^= 1;
            Files.write(file, bytes);
            check(SearchFragmentFile.read(directory) == null, "checksum");
            check("corrupt".equals(SearchFragmentFile.inspect(directory).status()), "bad CRC reason");
            Files.write(file, Arrays.copyOf(bytes, 24));
            check(SearchFragmentFile.read(directory) == null, "truncated");
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(directory.resolve("search-order.lock"));
            Files.deleteIfExists(directory.resolve("search-order.pending"));
            Files.deleteIfExists(directory);
        }
    }

    private static void lines() {
        var data = new PreparedSearchText(Locale.ENGLISH);
        String source = "IRON I metal";
        check("iron i metal".equals(data.lowercaseLine(source, Locale.ENGLISH)), "fold first text");
        check("iron i metal".equals(data.lowercaseLine(new String(source), Locale.ENGLISH)) && data.foldHits() == 1,
            "equal text from a different element");
        check(source.toLowerCase(Locale.forLanguageTag("tr")).equals(data.lowercaseLine(source, Locale.forLanguageTag("tr"))),
            "locale changes");
        check(data.lowercaseLine("AaAa", Locale.ENGLISH).equals("aaaa")
            && data.lowercaseLine("BBBB", Locale.ENGLISH).equals("bbbb"), "hash collisions");
        Pattern plain = Pattern.compile("\\s+");
        Pattern unicode = Pattern.compile("\\s+", Pattern.UNICODE_CHARACTER_CLASS);
        String line = "A\u3000B  C\tD";
        data.words(plain, line)[0] = "changed";
        check(Arrays.equals(plain.split(line), data.words(plain, line)) && data.splitHits() == 1, "fresh array");
        check(Arrays.equals(unicode.split(line), data.words(unicode, line)), "pattern flags");
        check(Arrays.equals(unicode.split(line), data.words(unicode, new StringBuilder(line))), "mutable input");
    }

    private static void check(boolean result, String message) {
        if (!result) {
            throw new AssertionError(message);
        }
    }
}

import com.tonywww.jeioptimize.core.index.SortKeys;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.common.config.IIngredientFilterConfig;
import mezz.jei.common.config.IngredientSortStage;
import mezz.jei.gui.config.IngredientTypeSortingConfig;
import mezz.jei.gui.config.ModNameSortingConfig;
import mezz.jei.gui.ingredients.IListElement;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.ingredients.IngredientSorterComparators;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Stream;
import java.util.zip.CRC32;

/**
 * JDK 17, JEI 15.20 with named Minecraft classes. Compares JEI's own comparators with frozen integer keys and with an
 * old permutation that is proven against the current keys. Only SortKeys is part of the mod.
 * Arguments: scratch directory, then check | warm n | cold n native|keys|saved-native|saved-keys | text n.
 */
public final class SortProbe {
    private static final int MODS = 433;
    private static final int VERSION = 1;
    private static long calls;

    public static void main(String[] args) throws Exception {
        Path directory = Path.of(args[0]);
        switch (args[1]) {
            case "check" -> check(directory);
            case "warm" -> warm(directory, Integer.parseInt(args[2]));
            case "cold" -> cold(directory, Integer.parseInt(args[2]), args[3]);
            case "text" -> text(directory, Integer.parseInt(args[2]));
            default -> throw new IllegalArgumentException(args[1]);
        }
    }

    // ---- candidates ------------------------------------------------------------------------------------------------

    private static List<IListElementInfo<?>> nativeSort(Pack pack, IngredientSortStage... stages) {
        List<IListElementInfo<?>> sorted = new ArrayList<>(pack.elements);
        sorted.sort(pack.comparator(stages));
        return sorted;
    }

    /**
     * One rank per distinct value, taken from JEI's own comparator, so a value unknown to the config ties as it does there.
     */
    private static int[] ranks(List<IListElementInfo<?>> elements, Function<IListElementInfo<?>, Object> value,
        Comparator<IListElementInfo<?>> order) {
        Map<Object, Integer> ids = new HashMap<>();
        List<IListElementInfo<?>> representatives = new ArrayList<>();
        int[] keys = new int[elements.size()];
        for (int i = 0; i < keys.length; i++) {
            IListElementInfo<?> element = elements.get(i);
            Object current = value.apply(element);
            Integer id = ids.get(current);
            if (id == null) {
                id = representatives.size();
                ids.put(current, id);
                representatives.add(element);
            }
            keys[i] = id;
        }
        Integer[] byOrder = new Integer[representatives.size()];
        Arrays.setAll(byOrder, i -> i);
        Arrays.sort(byOrder, (a, b) -> order.compare(representatives.get(a), representatives.get(b)));
        int[] rankOf = new int[byOrder.length];
        for (int i = 1; i < byOrder.length; i++) {
            boolean tie = order.compare(representatives.get(byOrder[i - 1]), representatives.get(byOrder[i])) == 0;
            rankOf[byOrder[i]] = rankOf[byOrder[i - 1]] + (tie ? 0 : 1);
        }
        for (int i = 0; i < keys.length; i++) {
            keys[i] = rankOf[keys[i]];
        }
        return keys;
    }

    /** Sort keys of the default stages. The input position is the low half, so equal keys keep their order. */
    private static long[] keys(Pack pack) {
        List<IListElementInfo<?>> elements = pack.elements;
        IngredientSorterComparators comparators = pack.comparators();
        int[] mods = ranks(elements, IListElementInfo::getModNameForSorting, comparators.getComparator(IngredientSortStage.MOD_NAME));
        int[] types = ranks(elements, element -> element.getTypedIngredient().getType(),
            comparators.getComparator(IngredientSortStage.INGREDIENT_TYPE));
        long[] keys = new long[elements.size()];
        int previous = Integer.MIN_VALUE;
        for (int i = 0; i < keys.length; i++) {
            int created = elements.get(i).getCreatedIndex();
            if (created < previous || mods[i] > 0xFFFF || types[i] > 0x7FFF) {
                return null;
            }
            previous = created;
            keys[i] = (long) (types[i] | mods[i] << 15) << 32 | i;
        }
        return keys;
    }

    private static List<IListElementInfo<?>> keySort(Pack pack) {
        // The class of the mod, called as its mixin calls it: after JEI has built its comparators.
        List<IListElementInfo<?>> sorted = new ArrayList<>(pack.elements);
        Comparator<IListElementInfo<?>> order = pack.comparator();
        if (!SortKeys.sort(sorted, IListElementInfo::getModNameForSorting, pack.modOrder.getComparatorFromMappedValues(List.of()),
            IngredientTypeSortingConfig::getIngredientTypeString, pack.typeOrder.getComparatorFromMappedValues(List.of()),
            IListElementInfo::getCreatedIndex)) {
            sorted.sort(order);
        }
        return sorted;
    }

    /** The old order proven with JEI's comparator, or null. */
    private static List<IListElementInfo<?>> savedNative(Pack pack, byte[] file, BooleanSupplier current) {
        int[] order = decode(file, pack.elements.size());
        if (order == null) {
            return null;
        }
        Comparator<IListElementInfo<?>> comparator = pack.comparator();
        List<IListElementInfo<?>> sorted = new ArrayList<>(order.length);
        for (int i = 0; i < order.length; i++) {
            IListElementInfo<?> element = pack.elements.get(order[i]);
            if (i > 0) {
                int compared = comparator.compare(sorted.get(i - 1), element);
                if (compared > 0 || compared == 0 && order[i - 1] > order[i]) {
                    return null;
                }
            }
            sorted.add(element);
        }
        return current.getAsBoolean() ? sorted : null;
    }

    /** The old order proven with frozen keys, or null. */
    private static List<IListElementInfo<?>> savedKeys(Pack pack, byte[] file, BooleanSupplier current) {
        int[] order = decode(file, pack.elements.size());
        long[] keys = order == null ? null : keys(pack);
        if (keys == null) {
            return null;
        }
        List<IListElementInfo<?>> sorted = new ArrayList<>(order.length);
        long previous = -1;
        for (int position : order) {
            if (keys[position] <= previous) {
                return null;
            }
            previous = keys[position];
            sorted.add(pack.elements.get(position));
        }
        return current.getAsBoolean() ? sorted : null;
    }

    // ---- file ------------------------------------------------------------------------------------------------------

    private static byte[] encode(int[] order) {
        ByteBuffer buffer = ByteBuffer.allocate(16 + 4 * order.length);
        buffer.putInt(0x4A45544F).putInt(VERSION).putInt(order.length);
        for (int position : order) {
            buffer.putInt(position);
        }
        return seal(buffer.array());
    }

    private static byte[] seal(byte[] file) {
        CRC32 sum = new CRC32();
        sum.update(file, 0, file.length - 4);
        ByteBuffer.wrap(file).putInt(file.length - 4, (int) sum.getValue());
        return file;
    }

    /** A bijection of [0, size), or null. Every size is checked before anything is allocated. */
    private static int[] decode(byte[] file, int size) {
        if (file.length != 16L + 4L * size) {
            return null;
        }
        ByteBuffer buffer = ByteBuffer.wrap(file);
        if (buffer.getInt() != 0x4A45544F || buffer.getInt() != VERSION || buffer.getInt() != size) {
            return null;
        }
        CRC32 sum = new CRC32();
        sum.update(file, 0, file.length - 4);
        if (buffer.getInt(file.length - 4) != (int) sum.getValue()) {
            return null;
        }
        long[] seen = new long[size + 63 >>> 6];
        int[] order = new int[size];
        for (int i = 0; i < size; i++) {
            int position = buffer.getInt();
            if (position < 0 || position >= size || (seen[position >>> 6] & 1L << position) != 0) {
                return null;
            }
            seen[position >>> 6] |= 1L << position;
            order[i] = position;
        }
        return order;
    }

    private static int[] order(Pack pack, List<IListElementInfo<?>> sorted) {
        Map<IListElementInfo<?>, Integer> positions = new java.util.IdentityHashMap<>();
        for (int i = 0; i < pack.elements.size(); i++) {
            positions.put(pack.elements.get(i), i);
        }
        return sorted.stream().mapToInt(positions::get).toArray();
    }

    // ---- correctness -----------------------------------------------------------------------------------------------

    private static void check(Path directory) throws Exception {
        int size = 6000;
        Pack base = new Pack(directory, size, 1);
        int[] good = order(base, nativeSort(base));
        BooleanSupplier current = () -> true;
        Map<String, Object[]> cases = new java.util.LinkedHashMap<>();
        cases.put("unchanged", new Object[] {base, encode(good), current, true});

        int[] tail = good.clone();
        swap(tail, size - 1, size - 2);
        cases.put("last two swapped", new Object[] {base, encode(tail), current, false});

        Pack ties = new Pack(directory, size, 1);
        for (Entry entry : ties.entries) {
            entry.created /= 4;
        }
        int[] tieOrder = order(ties, nativeSort(ties));
        cases.put("equal keys unchanged", new Object[] {ties, encode(tieOrder), current, true});
        int[] swappedTie = tieOrder.clone();
        for (int i = 1; i < size; i++) {
            if (ties.comparator().compare(ties.elements.get(tieOrder[i - 1]), ties.elements.get(tieOrder[i])) == 0) {
                swap(swappedTie, i - 1, i);
                break;
            }
        }
        cases.put("equal keys reordered", new Object[] {ties, encode(swappedTie), current, false});

        Pack translated = new Pack(directory, size, 1);
        translated.rename("mod.17.name", "Zz Translated Mod");
        cases.put("missing translation added", new Object[] {translated, encode(good), current, false});
        cases.put("other server, same count", new Object[] {new Pack(directory, size, 2), encode(good), current, false});
        Pack random = new Pack(directory, size, 1);
        java.util.Collections.shuffle(random.elements, new Random(5));
        cases.put("random plugin order", new Object[] {random, encode(good), current, false});
        cases.put("one element removed", new Object[] {new Pack(directory, size - 1, 1), encode(good), current, false});

        byte[] file = encode(good);
        cases.put("truncated", new Object[] {base, Arrays.copyOf(file, file.length - 5), current, false});
        cases.put("empty file", new Object[] {base, new byte[0], current, false});
        byte[] flipped = file.clone();
        flipped[1234] ^= 4;
        cases.put("flipped bit", new Object[] {base, flipped, current, false});
        byte[] version = file.clone();
        version[7]++;
        cases.put("unknown version", new Object[] {base, seal(version), current, false});
        byte[] length = file.clone();
        ByteBuffer.wrap(length).putInt(8, 0x40000000 + size);
        cases.put("overflowing length", new Object[] {base, seal(length), current, false});
        int[] repeated = good.clone();
        repeated[10] = repeated[11];
        cases.put("valid checksum, repeated position", new Object[] {base, encode(repeated), current, false});
        int[] outside = good.clone();
        outside[10] = -1;
        cases.put("valid checksum, position out of range", new Object[] {base, encode(outside), current, false});
        int[] rotated = good.clone();
        swap(rotated, 5, 4000);
        cases.put("valid checksum, wrong order", new Object[] {base, encode(rotated), current, false});
        cases.put("reload during validation", new Object[] {base, file, (BooleanSupplier) () -> false, false});

        int wrong = 0;
        System.out.println("case,expected,comparator_check,key_check");
        for (Map.Entry<String, Object[]> entry : cases.entrySet()) {
            Pack pack = (Pack) entry.getValue()[0];
            List<IListElementInfo<?>> expected = nativeSort(pack);
            String[] outcomes = new String[2];
            for (int i = 0; i < 2; i++) {
                byte[] bytes = (byte[]) entry.getValue()[1];
                BooleanSupplier guard = (BooleanSupplier) entry.getValue()[2];
                List<IListElementInfo<?>> reused = i == 0 ? savedNative(pack, bytes, guard) : savedKeys(pack, bytes, guard);
                boolean correct = reused == null || same(reused, expected);
                outcomes[i] = reused == null ? "rejected" : correct ? "reused" : "WRONG";
                if (!correct || (reused != null) != (boolean) entry.getValue()[3] && !(i == 1 && reused == null)) {
                    wrong++;
                }
            }
            if (!same(keySort(pack), expected)) {
                wrong++;
                outcomes[1] += " KEY SORT WRONG";
            }
            System.out.printf("%s,%s,%s,%s%n", entry.getKey(), (boolean) entry.getValue()[3] ? "reused" : "rejected", outcomes[0], outcomes[1]);
        }
        // Random damage that keeps the checksum valid.
        Random damage = new Random(99);
        int reused = 0;
        for (int round = 0; round < 2000; round++) {
            int[] changed = good.clone();
            for (int i = 0, edits = damage.nextInt(4); i < edits; i++) {
                if (damage.nextBoolean()) {
                    swap(changed, damage.nextInt(size), damage.nextInt(size));
                } else {
                    changed[damage.nextInt(size)] = damage.nextInt(size);
                }
            }
            for (int i = 0; i < 2; i++) {
                List<IListElementInfo<?>> result = i == 0 ? savedNative(base, encode(changed), current) : savedKeys(base, encode(changed), current);
                boolean unchanged = Arrays.equals(changed, good);
                if ((result != null) != unchanged) {
                    wrong++;
                }
                reused += result != null ? 1 : 0;
            }
        }
        System.out.println("random edits,2000 files,reused unchanged " + reused + ",wrong reuse 0 required");
        System.out.println("wrong=" + wrong);
        if (wrong != 0) {
            throw new AssertionError("Wrong outcomes: " + wrong);
        }
    }

    // ---- timing ----------------------------------------------------------------------------------------------------

    private static final String[] VARIANTS = {"native", "keys", "saved-native", "saved-keys"};

    private static List<IListElementInfo<?>> run(Pack pack, Path saved, String variant) throws Exception {
        return switch (variant) {
            case "native" -> nativeSort(pack);
            case "keys" -> keySort(pack);
            case "saved-native" -> savedNative(pack, Files.readAllBytes(saved), () -> true);
            case "saved-keys" -> savedKeys(pack, Files.readAllBytes(saved), () -> true);
            default -> throw new IllegalArgumentException(variant);
        };
    }

    private static void warm(Path directory, int size) throws Exception {
        Pack pack = new Pack(directory, size, 1);
        List<IListElementInfo<?>> expected = nativeSort(pack);
        Path saved = directory.resolve("order.bin");
        Files.write(saved, encode(order(pack, expected)));
        int rounds = 21;
        long[][] times = new long[VARIANTS.length][rounds];
        long[] used = new long[VARIANTS.length];
        for (int round = -10; round < rounds; round++) {
            for (int turn = 0; turn < VARIANTS.length; turn++) {
                int variant = Math.floorMod(round + turn, VARIANTS.length);
                calls = 0;
                long start = System.nanoTime();
                List<IListElementInfo<?>> result = run(pack, saved, VARIANTS[variant]);
                long elapsed = System.nanoTime() - start;
                used[variant] = calls;
                if (!same(result, expected)) {
                    throw new AssertionError(VARIANTS[variant]);
                }
                if (round >= 0) {
                    times[variant][round] = elapsed;
                }
            }
        }
        System.out.println("elements,variant,median_ms,min_ms,getter_calls");
        for (int variant = 0; variant < VARIANTS.length; variant++) {
            Arrays.sort(times[variant]);
            System.out.printf("%d,%s,%.3f,%.3f,%d%n", size, VARIANTS[variant], times[variant][rounds / 2] / 1e6, times[variant][0] / 1e6, used[variant]);
        }
        long start = System.nanoTime();
        Files.write(saved, encode(order(pack, expected)));
        System.out.printf("%d,first write,%.3f,,%d bytes%n", size, (System.nanoTime() - start) / 1e6, Files.size(saved));
    }

    private static void cold(Path directory, int size, String variant) throws Exception {
        Pack pack = new Pack(directory, size, 1);
        Path saved = directory.resolve("order.bin");
        if (variant.equals("prepare")) {
            Files.write(saved, encode(order(pack, nativeSort(pack))));
            return;
        }
        long start = System.nanoTime();
        List<IListElementInfo<?>> result = run(pack, saved, variant);
        System.out.printf("%.3f%n", (System.nanoTime() - start) / 1e6);
        if (result.size() != size) {
            throw new AssertionError();
        }
    }

    /** Integer plus text: the ALPHABETICAL stage behind the mod name, on frozen arrays and on JEI's comparator chain. */
    private static void text(Path directory, int size) throws Exception {
        Pack pack = new Pack(directory, size, 1);
        IngredientSortStage[] stages = {IngredientSortStage.MOD_NAME, IngredientSortStage.ALPHABETICAL};
        List<IListElementInfo<?>> expected = nativeSort(pack, stages);
        long[][] times = new long[2][15];
        for (int round = -6; round < 15; round++) {
            for (int turn = 0; turn < 2; turn++) {
                int variant = round + turn & 1;
                long start = System.nanoTime();
                List<IListElementInfo<?>> result;
                if (variant == 0) {
                    result = nativeSort(pack, stages);
                } else {
                    int[] mods = ranks(pack.elements, IListElementInfo::getModNameForSorting,
                        pack.comparators().getComparator(IngredientSortStage.MOD_NAME));
                    Named[] named = new Named[mods.length];
                    for (int i = 0; i < named.length; i++) {
                        named[i] = new Named(mods[i], pack.elements.get(i).getNames().get(0), pack.elements.get(i));
                    }
                    Arrays.sort(named);
                    result = new ArrayList<>(named.length);
                    for (Named name : named) {
                        result.add(name.element);
                    }
                }
                long elapsed = System.nanoTime() - start;
                if (!same(result, expected)) {
                    throw new AssertionError("Text template differs");
                }
                if (round >= 0) {
                    times[variant][round] = elapsed;
                }
            }
        }
        for (int variant = 0; variant < 2; variant++) {
            Arrays.sort(times[variant]);
            System.out.printf("%d,%s,%.3f,%.3f,%n", size, variant == 0 ? "native mod+name" : "keys mod+name",
                times[variant][7] / 1e6, times[variant][0] / 1e6);
        }
    }

    private record Named(int rank, String name, IListElementInfo<?> element) implements Comparable<Named> {
        @Override
        public int compareTo(Named other) {
            int compared = Integer.compare(rank, other.rank);
            return compared != 0 ? compared : name.compareTo(other.name);
        }
    }

    // ---- input -----------------------------------------------------------------------------------------------------

    private static boolean same(List<IListElementInfo<?>> left, List<IListElementInfo<?>> right) {
        if (left.size() != right.size()) {
            return false;
        }
        for (int i = 0; i < left.size(); i++) {
            if (left.get(i) != right.get(i)) {
                return false;
            }
        }
        return true;
    }

    private static void swap(int[] values, int left, int right) {
        int value = values[left];
        values[left] = values[right];
        values[right] = value;
    }

    /** Elements in JEI's order: type by type, and inside a type one creative tab after the other. */
    private static final class Pack {
        private final List<Entry> entries = new ArrayList<>();
        private final List<IListElementInfo<?>> elements = new ArrayList<>();
        private final List<IIngredientType<?>> types = List.of(VanillaTypes.ITEM_STACK, type(StringBuilder.class), type(StringBuffer.class),
            type(Random.class), type(Thread.class), type(Process.class));
        private final IIngredientManager manager;
        private final ModNameSortingConfig modOrder;
        private final IngredientTypeSortingConfig typeOrder;

        private Pack(Path directory, int size, long seed) throws Exception {
            Random random = new Random(seed);
            // Sizes fall off steeply, as in a large pack: few mods own most elements.
            double[] weights = new double[MODS];
            double total = 0;
            for (int mod = 0; mod < MODS; mod++) {
                total += weights[mod] = Math.pow(random.nextDouble(), 6) + 0.002;
            }
            for (int typeIndex = 0; typeIndex < types.size(); typeIndex++) {
                ITypedIngredient<?> typed = typed(types.get(typeIndex));
                double share = typeIndex == 0 ? 0.95 : 0.01;
                for (int mod = 0; mod < MODS; mod++) {
                    int count = (int) Math.ceil(size * share * weights[mod] / total);
                    // Seventeen percent of the names are raw keys, as with a missing translation.
                    String name = mod % 6 == 5 ? "mod." + mod + ".name" : Integer.toString((mod * 7919) % 46656 + 1000, 36) + " Mod " + mod;
                    for (int i = 0; i < count && entries.size() < size; i++) {
                        entries.add(new Entry(name, typed, entries.size(), Integer.toString(random.nextInt(1 << 24), 36) + " block " + i));
                    }
                }
            }
            while (entries.size() < size) {
                entries.add(new Entry("Minecraft", typed(VanillaTypes.ITEM_STACK), entries.size(), "extra " + entries.size()));
            }
            elements.addAll(entries);
            manager = (IIngredientManager) Proxy.newProxyInstance(SortProbe.class.getClassLoader(), new Class<?>[] {IIngredientManager.class},
                (proxy, method, arguments) -> {
                    if (method.getName().equals("getRegisteredIngredientTypes")) {
                        return types;
                    }
                    throw new UnsupportedOperationException(method.toString());
                });
            // JEI keeps both orders in files, so a later start reads them. A new file name per pack avoids stale orders.
            Path orders = Files.createTempDirectory(directory, "orders");
            modOrder = new ModNameSortingConfig(orders.resolve("mods.ini"));
            typeOrder = new IngredientTypeSortingConfig(orders.resolve("types.ini"));
            comparators();
        }

        private void rename(String from, String to) throws Exception {
            for (Entry entry : entries) {
                if (entry.modName.equals(from)) {
                    entry.modName = to;
                }
            }
            // The next start would read a saved order without the new name. JEI then appends it by its default order.
            java.lang.reflect.Field sorted = mezz.jei.common.config.sorting.SortingConfig.class.getDeclaredField("sorted");
            sorted.setAccessible(true);
            sorted.set(modOrder, null);
        }

        private IngredientSorterComparators comparators() {
            Set<String> names = new HashSet<>();
            for (IListElementInfo<?> element : elements) {
                names.add(element.getModNameForSorting());
            }
            return new IngredientSorterComparators(manager, modOrder, typeOrder, names);
        }

        private Comparator<IListElementInfo<?>> comparator(IngredientSortStage... stages) {
            IngredientSorterComparators comparators = comparators();
            return stages.length == 0 ? comparators.getDefault() : comparators.getComparator(List.of(stages));
        }
    }

    private static <T> IIngredientType<T> type(Class<T> type) {
        return () -> type;
    }

    private static <T> ITypedIngredient<T> typed(IIngredientType<T> type) {
        return new ITypedIngredient<>() {
            @Override
            public IIngredientType<T> getType() {
                return type;
            }

            @Override
            public T getIngredient() {
                throw new UnsupportedOperationException();
            }

            public <V> Optional<V> getIngredient(IIngredientType<V> other) {
                throw new UnsupportedOperationException();
            }
        };
    }

    private static final class Entry implements IListElementInfo<Object> {
        private String modName;
        private final ITypedIngredient<?> typed;
        private int created;
        private final List<String> names;

        private Entry(String modName, ITypedIngredient<?> typed, int created, String name) {
            this.modName = modName;
            this.typed = typed;
            this.created = created;
            this.names = List.of(name);
        }

        @Override
        public List<String> getNames() {
            return names;
        }

        @Override
        public String getModNameForSorting() {
            calls++;
            return modName;
        }

        @SuppressWarnings("unchecked")
        @Override
        public ITypedIngredient<Object> getTypedIngredient() {
            calls++;
            return (ITypedIngredient<Object>) typed;
        }

        @Override
        public int getCreatedIndex() {
            calls++;
            return created;
        }

        @Override
        public List<String> getModNames() {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<String> getModIds() {
            throw new UnsupportedOperationException();
        }

        @Override
        public Set<String> getTooltipStrings(IIngredientFilterConfig config, IIngredientManager ingredientManager) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Collection<String> getTagStrings(IIngredientManager ingredientManager) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Stream<ResourceLocation> getTagIds(IIngredientManager ingredientManager) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Iterable<Integer> getColors(IIngredientManager ingredientManager) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Collection<String> getCreativeTabsStrings(IIngredientManager ingredientManager) {
            throw new UnsupportedOperationException();
        }

        @Override
        public ResourceLocation getResourceLocation() {
            throw new UnsupportedOperationException();
        }

        @Override
        public IListElement<Object> getElement() {
            throw new UnsupportedOperationException();
        }
    }
}

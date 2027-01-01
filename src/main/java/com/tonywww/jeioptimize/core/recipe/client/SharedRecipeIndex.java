package com.tonywww.jeioptimize.core.recipe.client;

import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.function.BooleanSupplier;
import java.util.stream.Stream;

/**
 * Owned by one JEI IngredientToRecipesMap (one recipe type and role). Caller retains JEI's
 * single-writer discipline. Each UID sees only its own prefix of an append-only sequence.
 * Sharing is opportunistic, never calls recipe equality, and never changes UID enumeration.
 */
public final class SharedRecipeIndex<R> {
    private static final int MIN_PACK_KEYS = 16;
    private static final int MAX_PACK_KEYS = 1 << 20;
    private static final int MAX_PACK_CELLS = 1 << 22;
    private static final int MAX_RECIPE_IDS = 1 << 19;
    private final Map<Object, Row<R>> exact = new HashMap<>();
    private Map<Object, Row<R>> grouping;
    // Registration walks long runs of the same JEI ingredient type (null on legacy).
    private Object lastType;
    private Row<R> lastRow;
    private final StartupProfile.RecipeWrites writes = StartupProfile.ENABLED ? StartupProfile.recipeWrites() : null;
    private final boolean pack;

    public SharedRecipeIndex() {
        this(JeiOptFeatureFlags.compactRecipeIndex());
    }

    SharedRecipeIndex(boolean pack) {
        this.pack = pack;
    }

    private Row<R> exactWriter(Object type) {
        if (lastRow == null || lastType != type) {
            lastRow = exact.computeIfAbsent(type, ignored -> new Row<>());
            lastType = type;
        }
        return lastRow;
    }

    public void addLegacy(R recipe, Collection<?> uids) {
        Row<R> row = exactWriter(null);
        if (uids.getClass() == ArrayList.class) {
            // Small batches supplied by plugins can be cheaper than an iterator per recipe.
            // Custom collection implementations keep JEI's iterator semantics.
            var list = (ArrayList<?>) uids;
            for (int i = 0, n = list.size(); i < n; ++i) {
                row.add(list.get(i), recipe, writes);
            }
        } else {
            for (Object uid : uids) {
                row.add(uid, recipe, writes);
            }
        }
    }

    public void addExact(R recipe, Object type, Object uid) {
        exactWriter(type).add(uid, recipe, writes);
    }

    public void addGrouping(R recipe, Object type, Object uid) {
        if (grouping == null) {
            grouping = new HashMap<>();
        }
        grouping.computeIfAbsent(type, ignored -> new Row<>()).add(uid, recipe, writes);
    }

    public List<R> get(Object type, Object uid) {
        return view(find(exact, type, uid));
    }

    public List<R> get(Object type, Object uid, Object groupUid) {
        List<R> match = find(exact, type, uid);
        List<R> group = grouping == null ? null
            : find(grouping, type, Objects.equals(uid, groupUid) ? uid : groupUid);
        if (group == null || match == null) {
            return view(match == null ? group : match);
        }
        // Only JEI's two-list case is an equals-distinct snapshot, exact matches first.
        return Stream.concat(match.stream(), group.stream()).distinct().toList();
    }

    private static <R> List<R> find(Map<Object, Row<R>> rows, Object type, Object uid) {
        Row<R> row = rows.get(type);
        if (row == null) {
            return null;
        }
        int slot = row.byUid.getInt(uid);
        return slot < 0 ? null : new View<>(row, slot);
    }

    private static <R> List<R> view(List<R> match) {
        return match == null ? Collections.emptyList() : Collections.unmodifiableList(match);
    }

    public void compact() {
        exact.values().forEach(this::compact);
        if (grouping != null) {
            grouping.values().forEach(this::compact);
        }
    }

    private void compact(Row<R> row) {
        row.clearHints();
        // A singleton already occupies one flat reference. CSR would add three arrays to such rows.
        if (pack && row.storage.base == null && row.promoted > 0 && row.byUid.size() >= MIN_PACK_KEYS
            && row.byUid.size() <= MAX_PACK_KEYS && row.cells <= MAX_PACK_CELLS) {
            // Tiny rows do not amortize four arrays. Limit scratch space to one bounded row.
            RecipeIndexCompaction.submit(new Pack<>(row, writes));
        } else {
            row.storage.trim();
        }
    }

    int packedCells(Object type) {
        Row<R> row = exact.get(type);
        return row == null || row.storage.base == null ? 0 : row.storage.base.ordinals.length;
    }

    private static final class Row<R> {
        // Slot numbers never change, even across compaction or a hash table resize.
        private final Object2IntOpenHashMap<Object> byUid = new Object2IntOpenHashMap<>();
        private volatile Storage<R> storage = new Storage<>(null);
        private long cells, revision;
        private int promoted;
        // A bounded hint for adjacent UIDs with identical first two entries or the same split.
        private ArrayList<R> pair;
        private ArrayList<R> splitFrom;
        private ArrayList<R> split;
        private int splitAt;

        Row() {
            byUid.defaultReturnValue(-1);
        }

        void add(Object uid, R recipe, StartupProfile.RecipeWrites writes) {
            int next = byUid.size();
            int slot = byUid.putIfAbsent(uid, next);
            boolean first = slot < 0;
            Storage<R> current = storage;
            Object previous = first ? null : current.pending(slot);
            revision++;
            int stored;
            if (previous == null) {
                current.put(first ? next : slot, recipe == null ? Storage.NULL_RECIPE : recipe);
                stored = 1;
            } else if (previous instanceof Posting<?>) {
                stored = append(Storage.posting(previous), recipe);
            } else {
                stored = promote(current, slot, Storage.recipe(previous, 0), recipe);
            }
            cells += stored;
            if (writes != null) {
                writes.record(first, stored);
            }
        }

        private int promote(Storage<R> current, int slot, R singleton, R recipe) {
            boolean reuse = pair != null && pair.get(0) == singleton && pair.get(1) == recipe;
            if (!reuse) {
                pair = new ArrayList<>(2);
                pair.add(singleton);
                pair.add(recipe);
            }
            current.put(slot, new Posting<>(pair));
            promoted++;
            // When sharing the existing pair, release this slot's former inline reference.
            return reuse ? -1 : 1;
        }

        private int append(Posting<R> list, R recipe) {
            ArrayList<R> entries = list.entries;
            int size = list.length;
            int stored = 1;
            if (entries.size() == size) {
                entries.add(recipe);
            } else if (entries.get(size) == recipe) {
                stored = 0;
            } else {
                // Another UID has advanced down a different branch. Never mutate a shared prefix.
                if (splitFrom == entries && splitAt == size && split.get(size) == recipe) {
                    stored = 0;
                } else {
                    split = new ArrayList<>(size + 1);
                    for (int i = 0; i < size; i++) {
                        split.add(entries.get(i));
                    }
                    split.add(recipe);
                    splitFrom = entries;
                    splitAt = size;
                    stored += size;
                }
                list.entries = split;
            }
            list.length++;
            return stored;
        }

        void clearHints() {
            pair = splitFrom = split = null;
        }
    }

    private static final class Posting<R> {
        private ArrayList<R> entries;
        private int length = 2;

        Posting(ArrayList<R> entries) {
            this.entries = entries;
        }

        void trim() {
            if (length == entries.size()) {
                entries.trimToSize();
            }
        }
    }

    /** The initial builder is discarded in one swap. Runtime additions use a sparse append-only tail. */
    private static final class Storage<R> {
        // Empty slots are null. Store the recipe directly until the second edge, without
        // allocating a wrapper per UID. Only this private Posting class tags a shared list.
        private static final Object NULL_RECIPE = new Object();
        private final ArrayList<Object> building;
        private final Csr<R> base;
        private Int2ObjectOpenHashMap<Object> tails;

        @SuppressWarnings("unchecked")
        static <R> Posting<R> posting(Object value) {
            return (Posting<R>) value;
        }

        static int length(Object value) {
            return value instanceof Posting<?> list ? list.length : value == null ? 0 : 1;
        }

        @SuppressWarnings("unchecked")
        static <R> R recipe(Object value, int index) {
            if (value instanceof Posting<?> list) {
                return (R) list.entries.get(index);
            }
            return value == NULL_RECIPE ? null : (R) value;
        }

        static void trim(Object value) {
            if (value instanceof Posting<?> list) {
                list.trim();
            }
        }

        Storage(Csr<R> base) {
            this.base = base;
            this.building = base == null ? new ArrayList<>() : null;
        }

        Object pending(int slot) {
            return building != null ? building.get(slot) : tails == null ? null : tails.get(slot);
        }

        void put(int slot, Object list) {
            if (building != null) {
                if (building.size() == slot) {
                    building.add(list);
                } else {
                    building.set(slot, list);
                }
            } else {
                if (tails == null) {
                    tails = new Int2ObjectOpenHashMap<>();
                }
                tails.put(slot, list);
            }
        }

        int prefix(int slot) {
            return base == null || slot >= base.lengths.length ? 0 : base.lengths[slot];
        }

        void trim() {
            if (building == null && tails == null) {
                return;
            }
            for (Object list : building == null ? tails.values() : building) {
                trim(list);
            }
        }
    }

    /** A previously returned single-bucket view follows the same slot through the storage swap. */
    private static final class View<R> extends AbstractList<R> implements RandomAccess {
        private final Row<R> row;
        private final int slot;

        View(Row<R> row, int slot) {
            this.row = row;
            this.slot = slot;
        }

        @Override public R get(int index) {
            Storage<R> current = row.storage;
            int prefix = current.prefix(slot);
            if (index < prefix) {
                return current.base.get(slot, Objects.checkIndex(index, prefix));
            }
            Object list = current.pending(slot);
            int tail = Objects.checkIndex(index - prefix, Storage.length(list));
            return Storage.recipe(list, tail);
        }

        @Override public int size() {
            Storage<R> current = row.storage;
            return current.prefix(slot) + Storage.length(current.pending(slot));
        }
    }

    /** Offsets can repeat and lengths can differ when two UIDs share a prefix. */
    private record Csr<R>(int[] offsets, int[] lengths, int[] ordinals, Object[] recipes) {
        @SuppressWarnings("unchecked")
        R get(int slot, int index) {
            return (R) recipes[ordinals[offsets[slot] + index]];
        }
    }

    /** One row is built privately. An intervening append invalidates the attempt, never the input. */
    private static final class Pack<R> implements BooleanSupplier {
        private final Row<R> row;
        private final long revision;
        private final StartupProfile.RecipeWrites writes;
        private Reference2IntOpenHashMap<ArrayList<R>> starts;
        private Reference2IntOpenHashMap<R> ids;
        private ArrayList<R> recipes;
        private int[] offsets, lengths, ordinals;
        private int slot, next, position;
        private Csr<R> candidate;
        private long checked;
        private boolean trimOnly;

        Pack(Row<R> row, StartupProfile.RecipeWrites writes) {
            this.row = row;
            this.revision = row.revision;
            this.writes = writes;
        }

        @Override public boolean getAsBoolean() {
            if (row.revision != revision || row.storage.base != null) {
                return true;
            }
            List<Object> lists = row.storage.building;
            if (candidate != null) {
                return verifyAndInstall(lists);
            }
            if (trimOnly) {
                int end = Math.min(slot + 512, lists.size());
                while (slot < end) {
                    Storage.trim(lists.get(slot++));
                }
                return slot == lists.size();
            }
            if (offsets == null) {
                offsets = new int[lists.size()];
                lengths = new int[lists.size()];
                ordinals = new int[(int) row.cells];
                recipes = new ArrayList<>();
                starts = new Reference2IntOpenHashMap<>();
                starts.defaultReturnValue(-1);
                ids = new Reference2IntOpenHashMap<>();
                ids.defaultReturnValue(-1);
            }
            // An individual sequence may itself exceed the tick budget.
            int remaining = 512;
            while (slot < lists.size() && remaining > 0) {
                Object list = lists.get(slot);
                ArrayList<R> entries = list instanceof Posting<?> ? Storage.<R>posting(list).entries : null;
                if (position == 0) {
                    lengths[slot] = Storage.length(list);
                    int prior = entries == null ? -1 : starts.putIfAbsent(entries, next);
                    if (prior >= 0) {
                        offsets[slot++] = prior;
                        remaining--;
                        continue;
                    }
                    offsets[slot] = next;
                }
                // Copy the whole backing sequence once, including suffixes only visible to later UIDs.
                int count = entries == null ? 1 : entries.size();
                if (count - position > ordinals.length - next) {
                    return fallback();
                }
                while (position < count && remaining > 0) {
                    R recipe = Storage.recipe(list, position++);
                    int id = ids.putIfAbsent(recipe, recipes.size());
                    if (id == -1) {
                        id = recipes.size();
                        if (id >= MAX_RECIPE_IDS || id >= 9 * lists.size()) {
                            return fallback();
                        }
                        recipes.add(recipe);
                    }
                    ordinals[next++] = id;
                    remaining--;
                }
                if (position == count) {
                    position = 0;
                    slot++;
                }
            }
            if (slot < lists.size()) {
                return false;
            }
            // The directory costs two ints per key in place of one reference. Only promoted
            // slots eliminate a posting; each distinct backing list also saves its own header.
            if (next != ordinals.length || recipes.size() + lists.size() > 4 * row.promoted + 6 * starts.size()) {
                return fallback();
            }
            candidate = new Csr<>(offsets, lengths, ordinals, recipes.toArray());
            if (writes != null && Boolean.getBoolean("jet.benchmark.verifyCsr")) {
                slot = 0;
                return false;
            }
            return install();
        }

        // Benchmark-only identity check. Include repeated keys and shared prefixes, not just unique cells.
        private boolean verifyAndInstall(List<Object> lists) {
            int remaining = 512;
            while (slot < lists.size() && remaining > 0) {
                Object list = lists.get(slot);
                int length = Storage.length(list);
                if (length != candidate.lengths[slot]) {
                    throw new IllegalStateException("CSR posting length mismatch at slot " + slot);
                }
                while (position < length && remaining > 0) {
                    if (Storage.recipe(list, position) != candidate.get(slot, position)) {
                        throw new IllegalStateException("CSR recipe mismatch at slot " + slot + " index " + position);
                    }
                    position++;
                    remaining--;
                    checked++;
                }
                if (position == length) {
                    position = 0;
                    slot++;
                }
            }
            return slot == lists.size() && install();
        }

        private boolean install() {
            row.storage = new Storage<>(candidate);
            if (writes != null) {
                writes.packed(lengths.length, next, recipes.size(), checked);
            }
            return true;
        }

        private boolean fallback() {
            starts = null;
            ids = null;
            recipes = null;
            offsets = lengths = ordinals = null;
            trimOnly = true;
            slot = 0;
            return false;
        }
    }
}

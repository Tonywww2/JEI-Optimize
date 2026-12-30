package com.tonywww.jeioptimize.core.recipe.client;

import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.RandomAccess;
import java.util.stream.Stream;

/**
 * Owned by one JEI IngredientToRecipesMap (one recipe type and role). Caller retains JEI's
 * single-writer discipline. Each UID sees only its own prefix of an append-only sequence.
 * Sharing is opportunistic, never calls recipe equality, and never changes UID enumeration.
 */
public final class SharedRecipeIndex<R> {
    private final Map<Object, Row<R>> exact = new HashMap<>();
    private Map<Object, Row<R>> grouping;
    private final StartupProfile.RecipeWrites writes = StartupProfile.ENABLED ? StartupProfile.recipeWrites() : null;

    public void addLegacy(R recipe, Collection<?> uids) {
        Row<R> row = exact.computeIfAbsent(null, ignored -> new Row<>());
        for (Object uid : uids) {
            row.add(uid, recipe, writes);
        }
    }

    public void addExact(R recipe, Object type, Object uid) {
        exact.computeIfAbsent(type, ignored -> new Row<>()).add(uid, recipe, writes);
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
        Posting<R> match = find(exact, type, uid);
        Posting<R> group = grouping == null ? null
            : find(grouping, type, Objects.equals(uid, groupUid) ? uid : groupUid);
        if (group == null || match == null) {
            return view(match == null ? group : match);
        }
        // Only JEI's two-list case is an equals-distinct snapshot, exact matches first.
        return Stream.concat(match.stream(), group.stream()).distinct().toList();
    }

    private static <R> Posting<R> find(Map<Object, Row<R>> rows, Object type, Object uid) {
        Row<R> row = rows.get(type);
        return row == null ? null : row.byUid.get(uid);
    }

    private static <R> List<R> view(Posting<R> match) {
        return match == null ? Collections.emptyList() : Collections.unmodifiableList(match);
    }

    public void compact() {
        exact.values().forEach(Row::compact);
        if (grouping != null) {
            grouping.values().forEach(Row::compact);
        }
    }

    private static final class Row<R> {
        private final Object2ObjectOpenHashMap<Object, Posting<R>> byUid = new Object2ObjectOpenHashMap<>();
        // A bounded hint for adjacent UIDs with identical first two entries or the same split.
        private ArrayList<R> pair;
        private ArrayList<R> splitFrom;
        private ArrayList<R> split;
        private int splitAt;

        void add(Object uid, R recipe, StartupProfile.RecipeWrites writes) {
            Posting<R> list = byUid.get(uid);
            if (list == null) {
                byUid.put(uid, new Posting<>(recipe));
                if (writes != null) {
                    writes.record(true, 1);
                }
                return;
            }

            ArrayList<R> entries = list.entries;
            int size = list.length;
            int stored = 1;
            if (entries == null) {
                if (pair != null && pair.get(0) == list.first && pair.get(1) == recipe) {
                    // Drop this posting's inline singleton. Both references already exist.
                    stored = -1;
                } else {
                    pair = new ArrayList<>(2);
                    pair.add(list.first);
                    pair.add(recipe);
                }
                list.entries = pair;
                list.first = null;
            } else if (entries.size() == size) {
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
            list.advance();
            if (writes != null) {
                writes.record(false, stored);
            }
        }

        void compact() {
            pair = splitFrom = split = null;
            for (Posting<R> list : byUid.values()) {
                if (list.entries != null && list.length == list.entries.size()) {
                    list.entries.trimToSize();
                }
            }
        }
    }

    /** A retained single-bucket view must keep seeing later appends to this UID alone. */
    private static final class Posting<R> extends AbstractList<R> implements RandomAccess {
        private R first;
        private ArrayList<R> entries;
        private int length = 1;

        Posting(R first) {
            this.first = first;
        }

        void advance() {
            length++;
            modCount++;
        }

        @Override public R get(int index) {
            Objects.checkIndex(index, length);
            return entries == null ? first : entries.get(index);
        }

        @Override public int size() {
            return length;
        }
    }
}

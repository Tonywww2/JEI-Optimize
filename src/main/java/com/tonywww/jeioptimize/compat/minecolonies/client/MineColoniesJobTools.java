package com.tonywww.jeioptimize.compat.minecolonies.client;

import com.google.common.collect.ImmutableList;
import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.compat.minecolonies.PlainToolCandidate;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.lang.reflect.Field;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/** A negative tool check is valid only inside one synchronous JEI job registration. */
public final class MineColoniesJobTools {
    private static final String BUILT_INS = "com.minecolonies.api.equipment.ModEquipmentTypes";
    private static final ThreadLocal<MineColoniesJobTools> CURRENT = new ThreadLocal<>();
    private static final boolean VERIFY = StartupProfile.ENABLED && Boolean.getBoolean("jet.benchmark.verifyJobTools");
    private static final boolean NARROW = !Boolean.getBoolean("jet.disableJobCandidateScan");

    private final long generation = JeiOptExecutors.currentJeiStartGeneration();
    private final long revision = ResourceRevision.current();
    private final IdentityHashMap<Object, Item[]> rejected = new IdentityHashMap<>();
    private final IdentityHashMap<Item[], Boolean> verifiedTypes = VERIFY ? new IdentityHashMap<>() : null;
    private Object job;
    private List<ItemStack> source;
    private ItemStack[] entries;
    private boolean disabled;
    private int calls;
    private int hits;
    private int verified;

    private MineColoniesJobTools() {}

    public static void register(Runnable action) {
        var previous = CURRENT.get();
        var job = new MineColoniesJobTools();
        CURRENT.set(job);
        try (var phase = StartupProfile.phase("minecolonies-job")) {
            action.run();
            if (phase != null) {
                phase.count = job.hits;
                phase.detail = "calls=" + job.calls + " types=" + job.rejected.size() + " verified=" + job.verified
                    + " disabled=" + job.disabled + " candidates=" + (job.source == null ? 0 : job.source.size());
            }
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }

    public record Selection(Stream<ItemStack> stream, Predicate<ItemStack> check) {}

    public static Selection select(Object category, Object type, List<ItemStack> items,
        Stream<ItemStack> stream, Predicate<ItemStack> original) {
        MineColoniesJobTools scope = CURRENT.get();
        if (scope == null || type == null || stream.isParallel() || !(items instanceof ImmutableList<?>) || items.isEmpty()
            || items.size() > 131_072 || !category.getClass().getName().equals(
                "com.minecolonies.core.compatibility.jei.GenericRecipeCategory")) {
            return new Selection(stream, original);
        }
        return scope.prepare(category, type, items, stream, original);
    }

    private Selection prepare(Object category, Object type, List<ItemStack> items, Stream<ItemStack> stream,
        Predicate<ItemStack> original) {
        calls++;
        if (disabled || !current() || job != null && (job != category || source != items)) {
            disabled = true;
            return new Selection(stream, original);
        }
        Item[] misses = rejected.get(type);
        boolean first = misses == null;
        if (first) {
            if (rejected.size() >= 16 || !builtIn(type)) {
                return new Selection(stream, original);
            }
            job = category;
            source = items;
            misses = new Item[items.size()];
            rejected.put(type, misses);
        }
        if (NARROW && !first && (!VERIFY || verifiedTypes.containsKey(misses))) {
            if (entries == null) {
                entries = items.toArray(ItemStack[]::new);
            }
            return new Selection(StreamSupport.stream(new Candidates(misses), false), original);
        }
        return new Selection(stream, new ToolFilter(original, misses, first));
    }

    // ImmutableList fixes the references, not their contents. Walk the array in order and
    // recheck the mutable stack just before each use. Only possible matches reach Stream.filter.
    // Never precompute the whole filtered list: a custom predicate may mutate a later stack.
    private final class Candidates extends Spliterators.AbstractSpliterator<ItemStack> {
        private final Item[] misses;
        private int index;

        private Candidates(Item[] misses) {
            super(misses.length, Spliterator.ORDERED | Spliterator.NONNULL);
            this.misses = misses;
        }

        @Override
        public boolean tryAdvance(Consumer<? super ItemStack> next) {
            int start = index;
            while (index < entries.length) {
                int current = index++;
                ItemStack stack = entries[current];
                Item miss = misses[current];
                if (disabled || miss == null || miss != stack.getItem() || !PlainToolCandidate.unchanged(stack)) {
                    hits += current - start;
                    next.accept(stack);
                    return true;
                }
            }
            hits += index - start;
            return false;
        }
    }

    private boolean current() {
        return JeiOptRuntimeState.isCurrent(generation) && ResourceRevision.current() == revision;
    }

    // The verified stream is sequential and ordered. Keep its original stable sort, including every
    // mining-level callback. Never skip a tool, custom action, stateful stack or unknown candidate.
    private final class ToolFilter implements Predicate<ItemStack> {
        private final Predicate<ItemStack> original;
        private final Item[] misses;
        private final boolean first;
        private final boolean verify;
        private int index;

        private ToolFilter(Predicate<ItemStack> original, Item[] misses, boolean first) {
            this.original = original;
            this.misses = misses;
            this.first = first;
            this.verify = VERIFY && !first && verifiedTypes.put(misses, Boolean.TRUE) == null;
        }

        @Override
        public boolean test(ItemStack stack) {
            int i = index++;
            if (disabled || i >= misses.length || source.get(i) != stack) {
                disabled = true;
                return original.test(stack);
            }
            if (first) {
                boolean match = original.test(stack);
                if (!match && PlainToolCandidate.eligible(stack)) {
                    misses[i] = stack.getItem();
                }
                return match;
            }
            if (misses[i] == null || misses[i] != stack.getItem() || !PlainToolCandidate.unchanged(stack)) {
                return original.test(stack);
            }
            if (verify) {
                verified++;
                if (original.test(stack)) {
                    disabled = true;
                    ModInfo.LOGGER.warn("JET MineColonies tool selection mismatch, retaining native scan for this job");
                    return true;
                }
            }
            hits++;
            return false;
        }
    }

    private static boolean builtIn(Object type) {
        try {
            return ownedByMineColonies(type, "isEquipment");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unknown) {
            return false;
        }
    }

    private static boolean ownedByMineColonies(Object type, String name) throws ReflectiveOperationException {
        Field field = type.getClass().getDeclaredField(name);
        return field.trySetAccessible() && field.get(type).getClass().getNestHost().getName().equals(BUILT_INS);
    }
}

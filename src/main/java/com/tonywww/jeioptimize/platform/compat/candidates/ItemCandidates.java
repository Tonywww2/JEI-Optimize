package com.tonywww.jeioptimize.platform.compat.candidates;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import com.tonywww.jeioptimize.core.snapshot.OrderedCandidateDirectory;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.ingredients.IIngredientTypeWithSubtypes;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IIngredientManager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.LongUnaryOperator;

/** Client-thread only. The optional shared view never owns resolved, mutable stacks. */
public final class ItemCandidates {
    private static final String STACKS = "mezz.jei.common.ingredients.itemStacks.";
    private static final Set<String> TYPED = Set.of(STACKS + "NormalizedTypedItem",
        STACKS + "NormalizedTypedItemStack", STACKS + "FullTypedItemStack");
    private static final boolean DISABLED = Boolean.getBoolean("jet.disableSharedItemCandidates");
    private static final AtomicReference<WarmSlot> WARM = new AtomicReference<>();
    private static volatile WeakReference<ItemCandidates> previous = new WeakReference<>(null);

    private final long generation = JeiOptRuntimeState.currentGeneration();
    private final long revision = ResourceRevision.current();
    private final WeakReference<IIngredientManager> owner;
    private final OrderedCandidateDirectory<Item, Object> rows;
    private final boolean reused;

    private ItemCandidates(IIngredientManager owner, OrderedCandidateDirectory<Item, Object> rows, boolean reused) {
        this.owner = new WeakReference<>(owner);
        this.rows = rows;
        this.reused = reused;
    }

    private static final class WarmSlot {
        final long generation = JeiOptRuntimeState.currentGeneration();
        final long revision = ResourceRevision.current();
        final CompletableFuture<Void> lifetime = new CompletableFuture<>();
        volatile ItemCandidates ready;
    }

    @FunctionalInterface
    public interface Scheduler {
        void enqueue(long generation, CompletableFuture<?> owner, BooleanSupplier step);
    }

    /**
     * Optional preheat. No waiting or producer barrier. Keep only a complete typed directory
     * until publication and compare all row identities again at each callback.
     */
    public static void preheat(IIngredientManager manager, Scheduler scheduler, LongUnaryOperator sliceDeadline) {
        if (DISABLED || Boolean.getBoolean("jet.disableItemCandidatePreheat") || manager == null
            || !manager.getClass().getName().equals("mezz.jei.library.ingredients.IngredientManager")
            || TypedView.API == null) {
            return;
        }
        Runtime vm = Runtime.getRuntime();
        if (vm.maxMemory() - vm.totalMemory() + vm.freeMemory() < 256L * 1024 * 1024) return;
        WarmSlot slot = new WarmSlot();
        WarmSlot old = WARM.getAndSet(slot);
        if (old != null) {
            old.lifetime.cancel(false);
        }
        slot.lifetime.whenComplete((ignored, error) -> WARM.compareAndSet(slot, null));
        JeiOptRuntimeState.track(slot.generation, slot.lifetime);
        scheduler.enqueue(slot.generation, slot.lifetime, new BooleanSupplier() {
            private Iterator<?> source;
            private OrderedCandidateDirectory.Builder<Item, Object> builder;
            private int count;
            private int slices;
            private long elapsed;

            @Override
            public boolean getAsBoolean() {
                if (slot.revision != ResourceRevision.current() || WARM.get() != slot) {
                    slot.lifetime.cancel(false);
                    return true;
                }
                long start = System.nanoTime();
                long deadline = Math.min(start + 750_000L, sliceDeadline.applyAsLong(start));
                if (deadline - start < 50_000L) {
                    return false;
                }
                try {
                    if (source == null) {
                        Object raw = TypedView.API.entries.invoke(manager, VanillaTypes.ITEM_STACK);
                        if (!(raw instanceof Collection<?> values) || values.size() < 4096 || values.size() > 250_000) {
                            slot.lifetime.cancel(false);
                            return true;
                        }
                        source = values.iterator();
                        builder = new OrderedCandidateDirectory.Builder<>(values.size());
                    }
                    slices++;
                    while (source.hasNext()) {
                        if ((count & 31) == 0 && System.nanoTime() - deadline >= 0) {
                            elapsed += System.nanoTime() - start;
                            return false;
                        }
                        Object row = source.next();
                        Item key = TypedView.API.key(row);
                        if (key == null) {
                            slot.lifetime.cancel(false);
                            return true;
                        }
                        builder.append(key, row);
                        count++;
                    }
                    if (WARM.get() != slot || slot.revision != ResourceRevision.current()
                        || !JeiOptRuntimeState.isCurrent(slot.generation)) {
                        slot.lifetime.cancel(false);
                        return true;
                    }
                    slot.ready = new ItemCandidates(manager, builder.build(), false);
                    if (Boolean.getBoolean("jet.benchmark")) {
                        ModInfo.LOGGER.info("JET item candidate preheat: source={}, slices={}, workNs={}",
                            count, slices, elapsed + (System.nanoTime() - start));
                    }
                } catch (ReflectiveOperationException | RuntimeException | LinkageError changed) {
                    // Including a concurrent manager modification. The callback still owns the normal path.
                    slot.lifetime.cancel(false);
                }
                return true;
            }
        });
    }

    public static void clear(long generation) {
        WarmSlot slot = WARM.get();
        if (slot != null && slot.generation == generation && WARM.compareAndSet(slot, null)) {
            slot.lifetime.cancel(false);
        }
        var ref = previous;
        var directory = ref.get();
        if (directory != null && directory.generation == generation) {
            ref.clear();
        }
    }

    public boolean reused() {
        return reused;
    }

    private boolean current() {
        return JeiOptRuntimeState.isCurrent(generation) && revision == ResourceRevision.current();
    }

    /** The event already copied its input, or this JEI has no raw typed view. Never share that input. */
    public static ItemCandidates local(Collection<?> entries) {
        try {
            return new ItemCandidates(null, new OrderedCandidateDirectory<>(entries, value -> {
                if (value instanceof ItemStack stack && stack.getClass() == ItemStack.class && !stack.isEmpty()) {
                    return stack.getItem();
                }
                return null;
            }), false);
        } catch (RuntimeException | LinkageError unsupported) {
            return null;
        }
    }

    /** Called once per consumer, never per rule. Rebind even on a same-size manager change. */
    public static ItemCandidates typed(IIngredientManager manager, int expected) {
        if (DISABLED || !JeiOptCompatibilityState.hasCandidateConsumer()
            || !manager.getClass().getName().equals("mezz.jei.library.ingredients.IngredientManager")
            || TypedView.API == null) {
            return null;
        }
        long generation = JeiOptRuntimeState.currentGeneration();
        long revision = ResourceRevision.current();
        try {
            Object raw = TypedView.API.entries.invoke(manager, VanillaTypes.ITEM_STACK);
            if (!(raw instanceof Collection<?> values) || values.size() != expected) {
                return null;
            }
            WarmSlot slot = WARM.get();
            ItemCandidates cached = slot == null ? null : slot.ready;
            if (cached == null) {
                cached = previous.get();
            }
            var retained = cached != null && cached.owner.get() == manager && cached.current()
                ? cached.rows.afterRemovals(values) : null;
            ItemCandidates directory = new ItemCandidates(manager, retained != null ? retained
                : new OrderedCandidateDirectory<>(values, TypedView.API::key), retained != null);
            if (!JeiOptRuntimeState.isCurrent(generation) || ResourceRevision.current() != revision) {
                return null;
            }
            previous = new WeakReference<>(directory);
            return directory;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            return null;
        }
    }

    /** null signals fallback. Resolve only selected rows, in their source order, at the original iteration site. */
    public List<Object> select(Collection<Item> requested) {
        if (!current()) {
            return null;
        }
        Collection<Item> keys = Aliases.expand(requested);
        return keys == null || !current() ? null : rows.selectAll(keys);
    }

    public static ItemStack resolve(Object value) {
        return value instanceof ItemStack stack ? stack : (ItemStack) ((ITypedIngredient<?>) value).getIngredient();
    }

    /** These public methods are absent from the oldest supported API. Do not link them at class load time. */
    private record TypedView(Method entries, Method base) {
        private static final TypedView API = lookup();

        private static TypedView lookup() {
            try {
                // The API defaults may reconstruct every stack. Only use the concrete, lazy JEI view.
                ClassLoader loader = ItemCandidates.class.getClassLoader();
                Class.forName("mezz.jei.library.ingredients.IngredientManager", false, loader)
                    .getDeclaredMethod("getAllTypedIngredients", IIngredientType.class);
                Class.forName(STACKS + "TypedItemStack", false, loader)
                    .getDeclaredMethod("getBaseIngredient", IIngredientTypeWithSubtypes.class);
                return new TypedView(IIngredientManager.class.getMethod("getAllTypedIngredients", IIngredientType.class),
                    ITypedIngredient.class.getMethod("getBaseIngredient", IIngredientTypeWithSubtypes.class));
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
                return null;
            }
        }

        private Item key(Object row) {
            if (row instanceof ITypedIngredient<?> typed && TYPED.contains(row.getClass().getName())
                && typed.getType() == VanillaTypes.ITEM_STACK) {
                try {
                    if (base.invoke(row, VanillaTypes.ITEM_STACK) instanceof Item key && key != Items.AIR) {
                        return key;
                    }
                } catch (ReflectiveOperationException unsupported) {
                    return null;
                }
            }
            return null;
        }
    }

    /**
     * One Enough Item may replace a newly constructed stack and broaden is(Item) in the opposite
     * direction. Include both directions; the original predicate still decides every match.
     */
    private record Aliases(Method sources, Method replacement) {
        private static final Aliases API = lookup();

        private static Aliases lookup() {
            try {
                Class<?> cache = Class.forName("com.mafuyu404.oneenoughitem.init.ItemReplacementCache", false,
                    ItemCandidates.class.getClassLoader());
                return new Aliases(cache.getMethod("sourcesOf", Item.class), cache.getMethod("replacementOf", Item.class));
            } catch (ClassNotFoundException absent) {
                return new Aliases(null, null);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
                return null;
            }
        }

        private static Collection<Item> expand(Collection<Item> keys) {
            if (API == null || keys.contains(Items.AIR)) {
                return null;
            }
            if (API.sources == null) {
                return keys;
            }
            var result = new ArrayList<>(keys);
            try {
                for (var key : keys) {
                    if (!API.addSources(key, result)) {
                        return null;
                    }
                    Object replacement = API.replacement.invoke(null, key);
                    if (replacement != null) {
                        if (!(replacement instanceof Item alias) || !API.addSources(alias, result)) {
                            return null;
                        }
                        result.add(alias);
                    }
                }
                return result;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
                return null;
            }
        }

        private boolean addSources(Item item, List<Item> result) throws ReflectiveOperationException {
            if (!(sources.invoke(null, item) instanceof Collection<?> aliases)) {
                return false;
            }
            for (Object alias : aliases) {
                if (!(alias instanceof Item source)) {
                    return false;
                }
                result.add(source);
            }
            return true;
        }
    }
}

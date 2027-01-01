package com.tonywww.jeioptimize.platform.compat.kubejs;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import com.tonywww.jeioptimize.platform.compat.candidates.ItemCandidates;
import com.tonywww.jeioptimize.platform.recipe.RecipeIngredientAccess;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.function.Predicate;

/** One synchronous event. KubeJS still converts, tests, deduplicates and removes its matches. */
public final class KubeJsHideIndex {
    private static final int MIN_CATALOG_SIZE = 512;
    private static final int LARGE_CATALOG = 4096;
    private static final int MAX_CHOICES = 1024;
    private static final boolean PROFILE = Boolean.getBoolean("jet.benchmark");
    private final long started = PROFILE ? System.nanoTime() : 0;
    private final long generation = JeiOptRuntimeState.currentGeneration();
    private final long revision = ResourceRevision.current();
    private final Invalidation changes = new Invalidation();
    private ItemCandidates directory;
    private int requests;
    private int indexed;
    private int candidates;
    private int sourceSize;
    private int partial;
    private int regex;
    private long buildNanos;
    private boolean listening;
    private boolean reused;
    private boolean typed;
    private boolean exposed;

    public interface PartialItems {
        Item jet$partialItem();
    }

    /** Only implemented where the holder set's contains() builds its Set from contents(). */
    public interface ResolvedRegex { }

    public Iterator<?> select(IJeiRuntime runtime, Collection<?> entries, Iterator<?> original, Predicate<?> predicate) {
        if (++requests == 1) {
            sourceSize = entries.size();
        }
        if (!current() || entries.size() < MIN_CATALOG_SIZE) {
            return original;
        }
        if (entries.size() < LARGE_CATALOG && requests <= 2) {
            return original;
        }
        List<Item> keys = keys(predicate);
        if (keys == null) {
            //? if forge {
            // An empty or very broad vanilla disjunction still gets its original scan. Its
            // read-only membership check need not discard the directory used by later rules.
            if (predicate != null && predicate.getClass() == Ingredient.class) {
                return original;
            }
            //?}
            // Unknown code may mutate the stacks. Subsequent rules may build a fresh local view
            // but cannot reuse typed keys from before the call.
            exposed = true;
            directory = null;
            return original;
        }
        // A short list of cheap rules over an already materialized snapshot does not pay for
        // a cold directory. The lazy JEI view and expensive predicates still start on rule one.
        if (directory == null && requests <= 2 && entries instanceof List<?> && keys.size() == 1
            && partial == 0 && regex == 0) {
            return original;
        }
        if (directory == null) {
            IIngredientManager manager = runtime.getIngredientManager();
            if (!listening) {
                if (!manager.getClass().getName().equals("mezz.jei.library.ingredients.IngredientManager")) {
                    changes.invalid = true;
                    return original;
                }
                try {
                    manager.registerIngredientListener(changes);
                } catch (UnsupportedOperationException | LinkageError unsupported) {
                    changes.invalid = true;
                    return original;
                }
                listening = true;
            }
            long start = PROFILE ? System.nanoTime() : 0L;
            sourceSize = entries.size();
            // The newer event owns a List.copyOf snapshot. Never replace those object references
            // with a second lookup from the live manager.
            //? if forge {
            if (!exposed && !(entries instanceof List<?>)) {
                directory = ItemCandidates.typed(manager, sourceSize);
                typed |= directory != null;
            }
            //?}
            if (directory == null) {
                directory = ItemCandidates.local(entries);
            }
            if (PROFILE) {
                buildNanos += System.nanoTime() - start;
            }
            if (directory == null) {
                changes.invalid = true;
                return original;
            }
            reused |= directory.reused();
        }
        if (!current() || entries.size() != sourceSize) {
            changes.invalid = true;
            return original;
        }
        List<Object> selected = directory.select(keys);
        if (selected == null || !current()) {
            return original;
        }
        indexed++;
        candidates += selected.size();
        return typed ? selected.stream().map(ItemCandidates::resolve).iterator() : selected.iterator();
    }

    private boolean current() {
        return !changes.invalid && JeiOptRuntimeState.isCurrent(generation) && revision == ResourceRevision.current();
    }

    private List<Item> keys(Predicate<?> predicate) {
        if (predicate instanceof PartialItems partialItems
            && predicate.getClass().getName().equals("net.minecraftforge.common.crafting.PartialNBTIngredient")) {
            Item item = partialItems.jet$partialItem();
            if (item != null) {
                partial++;
                return List.of(item);
            }
            return null;
        }
        if (predicate == null || predicate.getClass() != Ingredient.class) {
            return null;
        }
        Ingredient ingredient = (Ingredient) predicate;
        //? if >=26.1 {
        /*if (ingredient.isCustom()) {
            return null;
        }
        var values = ingredient.getValues();
        boolean regexSet = values instanceof ResolvedRegex
            && values.getClass().getName().equals("dev.latvian.mods.kubejs.holder.RegExHolderSet");
        if (!regexSet && !(values instanceof net.minecraft.core.HolderSet.Direct<?>)) {
            return null;
        }
        // Use KubeJS's actual registry lookup and Pattern.find results, including unanchored matches.
        int size = values.size();
        if (size > MAX_CHOICES) {
            return null;
        }
        var keys = new ArrayList<Item>(size);
        for (int i = 0; i < size; i++) {
            var holder = values.get(i);
            if (!holder.isBound() || !(holder instanceof net.minecraft.core.Holder.Reference<?>)) {
                return null;
            }
            keys.add(holder.value());
        }
        if (regexSet) {
            regex++;
        }
        return keys;
        *///?} else {
        ItemStack[] choices = RecipeIngredientAccess.items(ingredient);
        if (choices.length == 0 || choices.length > MAX_CHOICES) {
            return null;
        }
        if (choices.length == 1) {
            return choices[0].isEmpty() ? null : List.of(choices[0].getItem());
        }
        // A list of ordinary items is merged into one vanilla Ingredient. Pass every key
        // through alias expansion and merge by source ordinal, never by rule order.
        var keys = new ArrayList<Item>(choices.length);
        for (ItemStack choice : choices) {
            if (choice.isEmpty()) {
                return null;
            }
            keys.add(choice.getItem());
        }
        return keys;
        //?}
    }

    public void finish() {
        directory = null;
        changes.invalid = true;
        if (PROFILE && requests > 0) {
            ModInfo.LOGGER.info("JET KubeJS hide items: source={}, indexed={}, candidates={}, scans={}, "
                    + "partial={}, regex={}, typed={}, reused={}, buildNs={}, hideWindowNs={}",
                sourceSize, indexed, candidates, requests - indexed, partial, regex, typed, reused, buildNanos,
                System.nanoTime() - started);
        }
    }

    public static long beginRemoval() {
        return PROFILE ? System.nanoTime() : 0;
    }

    public static void endRemoval(long start) {
        if (PROFILE && start != 0) {
            ModInfo.LOGGER.info("JET KubeJS afterPosted: removeAndNotifyNs={}", System.nanoTime() - start);
        }
    }

    /** The manager may retain this listener. It must never keep the event, its index or any stack alive. */
    private static final class Invalidation implements IIngredientManager.IIngredientListener {
        private volatile boolean invalid;

        @Override
        public <V> void onIngredientsAdded(IIngredientHelper<V> helper, Collection<ITypedIngredient<V>> ingredients) {
            invalid = true;
        }

        // Newer JEI releases can replace entries without changing the size of the collection.
        public <V> void onIngredientsUpdated(IIngredientHelper<V> helper, Collection<ITypedIngredient<V>> ingredients) {
            invalid = true;
        }

        @Override
        public <V> void onIngredientsRemoved(IIngredientHelper<V> helper, Collection<ITypedIngredient<V>> ingredients) {
            invalid = true;
        }
    }
}

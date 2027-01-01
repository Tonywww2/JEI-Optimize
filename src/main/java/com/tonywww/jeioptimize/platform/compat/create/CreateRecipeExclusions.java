package com.tonywww.jeioptimize.platform.compat.create;

import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import net.minecraft.world.item.crafting.Recipe;
//? if forge {
import net.minecraft.world.item.crafting.BlastingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.item.crafting.SmokingRecipe;
//?}

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.function.Function;

/** Index one local exclusion list. Unknown predicates still run in their original encounter order. */
public final class CreateRecipeExclusions<T> extends AbstractList<T> {
    private final long revision = ResourceRevision.current();
    private final List<T> source;
    private final int size;
    private final IdentityHashMap<Object, IntArrayList> positions = new IdentityHashMap<>();
    private final IntArrayList unknown = new IntArrayList();

    public CreateRecipeExclusions(List<T> source, Function<T, ?> key) {
        this.source = source;
        this.size = source.size();
        for (int i = 0; i < size; ++i) {
            Object item = key.apply(source.get(i));
            if (item == null) {
                unknown.add(i);
            } else {
                positions.computeIfAbsent(item, ignored -> new IntArrayList(1)).add(i);
            }
        }
    }

    public static List<Recipe<?>> prepare(List<Recipe<?>> recipes) {
        if (recipes.getClass() != ArrayList.class || recipes.size() < 32 || recipes.size() > 65_536) {
            return recipes;
        }
        var index = new CreateRecipeExclusions<>(recipes, recipe -> input(recipe, true));
        return index.unknown.size() * 2 > index.size ? recipes : index;
    }

    public static Iterator<Recipe<?>> candidates(List<Recipe<?>> exclusions, Recipe<?> recipe) {
        if (exclusions instanceof CreateRecipeExclusions<Recipe<?>> index) {
            return index.candidates(input(recipe, false));
        }
        return exclusions.iterator();
    }

    // Create tests the first alternative of the left recipe against the entire right predicate.
    // Only a plain, single-alternative right predicate can be ruled out by an item mismatch.
    private static Object input(Recipe<?> recipe, boolean exclusion) {
        //? if forge {
        if (recipe == null) {
            return null;
        }
        Class<?> type = recipe.getClass();
        if (type == SmeltingRecipe.class || type == BlastingRecipe.class || type == SmokingRecipe.class) {
            try {
                var inputs = recipe.getIngredients();
                if (inputs.size() != 1 || inputs.get(0).getClass() != Ingredient.class || !inputs.get(0).isSimple()) {
                    return null;
                }
                var alternatives = inputs.get(0).getItems();
                if (alternatives.length == 0 || exclusion && alternatives.length != 1 || alternatives[0].isEmpty()) {
                    return null;
                }
                return alternatives[0].getItem();
            } catch (RuntimeException | LinkageError unavailable) {
                // Leave error handling to the original predicate if this entry is actually visited.
            }
        }
        //?}
        return null;
    }

    @Override
    public int size() {
        return source.size();
    }

    @Override
    public T get(int index) {
        return source.get(index);
    }

    public Iterator<T> candidates(Object key) {
        if (key == null || source.size() != size || ResourceRevision.current() != revision) {
            return source.iterator();
        }
        IntArrayList matching = positions.get(key);
        int matches = matching == null ? 0 : matching.size();
        if (matches == 0 && unknown.isEmpty()) {
            return java.util.Collections.emptyIterator();
        }
        return new Iterator<>() {
            private int known;
            private int dynamic;

            @Override
            public boolean hasNext() {
                return known < matches || dynamic < unknown.size();
            }

            @Override
            public T next() {
                if (!hasNext()) {
                    throw new NoSuchElementException();
                }
                if (known < matches && (dynamic == unknown.size() || matching.getInt(known) < unknown.getInt(dynamic))) {
                    return source.get(matching.getInt(known++));
                }
                return source.get(unknown.getInt(dynamic++));
            }
        };
    }
}

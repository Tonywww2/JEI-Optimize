package com.tonywww.jeioptimize.core.recipe;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

public final class GenerationAwareRecipeIndex<T> {
    private Map<T, T> recipesByIdentity = new HashMap<>();

    private long generation = Long.MIN_VALUE;
    private Collection<?> trackedRecipes;
    private boolean active;
    private boolean broken;

    public synchronized boolean prepare(Collection<T> recipes, long expectedGeneration, boolean enabled) {
        if (expectedGeneration < generation) {
            return false;
        }
        if (expectedGeneration != generation) {
            clear(expectedGeneration);
        }
        if (!enabled || broken) {
            return false;
        }
        if (trackedRecipes != recipes) {
            trackedRecipes = recipes;
            recipesByIdentity.clear();
            for (T recipe : recipes) {
                recipesByIdentity.putIfAbsent(recipe, recipe);
            }
            active = true;
        }
        return active;
    }

    public synchronized boolean usable(Collection<T> recipes, long expectedGeneration, boolean enabled) {
        if (!prepare(recipes, expectedGeneration, enabled)) {
            return false;
        }
        if (recipesByIdentity.size() != recipes.size()) {
            clear(expectedGeneration);
            broken = true;
            return false;
        }
        return true;
    }

    public synchronized T find(T recipe) {
        return recipesByIdentity.get(recipe);
    }

    public synchronized void added(Collection<T> recipes, T recipe) {
        if (active && !broken && trackedRecipes == recipes) {
            recipesByIdentity.putIfAbsent(recipe, recipe);
        }
    }

    public synchronized void removed(Collection<T> recipes, T recipe) {
        if (active && !broken && trackedRecipes == recipes) {
            recipesByIdentity.remove(recipe);
        }
    }

    public synchronized boolean broken() {
        return broken;
    }

    public synchronized void clear(long currentGeneration) {
        generation = currentGeneration;
        trackedRecipes = null;
        recipesByIdentity = new HashMap<>();
        active = false;
        broken = false;
    }
}
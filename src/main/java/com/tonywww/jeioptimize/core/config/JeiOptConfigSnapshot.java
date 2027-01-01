package com.tonywww.jeioptimize.core.config;

import java.util.Set;

public final class JeiOptConfigSnapshot {
    private static volatile Snapshot current;

    private JeiOptConfigSnapshot() {
    }

    public static void capture() {
        if (!JeiOptConfig.SPEC.isLoaded()) {
            current = null;
            return;
        }
        current = new Snapshot(
            JeiOptConfig.GENERAL_ENABLED.get(),
            JeiOptConfig.DIAGNOSTICS_TOOLTIP_SEARCH_METRICS.get(),
            JeiOptConfig.DIAGNOSTICS_MEMORY.get(),
            JeiOptConfig.ASYNC_TOOLTIP_SEARCH_INDEX.get(),
            JeiOptConfig.SYNC_TOOLTIP_STRING_CACHE.get() && JeiOptConfig.SYNC_CACHE_SCOPE.get(),
            JeiOptConfig.SYNC_FIX_MINECOLONIES_ATTRIBUTE_MODIFIERS.get(),
            JeiOptConfig.CONTENT_INDEXED_BREWING_LOOKUP.get(),
            JeiOptConfig.CONTENT_SKIP_REDUNDANT_MENU_UPDATES.get(),
            JeiOptConfig.SYNC_LAZY_RECIPE_LAYOUTS.get(),
            JeiOptConfig.SYNC_LAZY_RECIPE_LAYOUT_THRESHOLD.get(),
            JeiOptConfig.ASYNC_WORKER_THREADS.get(),
            JeiOptConfig.ASYNC_PARALLEL_THRESHOLD.get(),
            JeiOptConfig.ASYNC_DEFERRED_INGREDIENT_FILTER.get() || JeiOptConfig.ASYNC_PARALLEL_INGREDIENT_FILTER.get(),
            JeiOptConfig.ASYNC_PARALLEL_VANILLA_RECIPES.get(),
            JeiOptConfig.ASYNC_STARTUP.get(),
            JeiMainThreadPluginPolicy.normalizeEntries(JeiOptConfig.ASYNC_MAIN_THREAD_PLUGINS.get()),
            JeiOptConfig.SYNC_COMPACT_RECIPE_INDEX.get(),
            JeiOptConfig.ASYNC_BUDGETED_PUBLICATION.get(),
            JeiOptConfig.ASYNC_FRAME_SLACK.get(),
            JeiOptConfig.ASYNC_OVERLAPPED_EXTRACTION.get(),
            JeiOptConfig.ASYNC_PRE_SORT.get(),
            Set.copyOf(JeiOptConfig.ASYNC_PARALLEL_RECIPE_PLUGINS.get()),
            JeiOptConfig.ASYNC_ADAPTIVE_SCHEDULING.get(),
            JeiOptConfig.ASYNC_INGREDIENT_FILTER_BUDGET_MS.get(),
            JeiOptConfig.ASYNC_INGREDIENT_FILTER_CHUNK_SIZE.get()
        );
    }

    public static void clear() {
        current = null;
    }

    static Snapshot current() {
        return current;
    }

    record Snapshot(
        boolean enabled,
        boolean tooltipSearchMetrics,
        boolean memoryDiagnostics,
        boolean tooltipSearchIndex,
        boolean tooltipStringCache,
        boolean fixMineColoniesAttributeModifiers,
        boolean indexedBrewingLookup,
        boolean skipRedundantMenuUpdates,
        boolean lazyRecipeLayouts,
        int lazyRecipeLayoutThreshold,
        int workerThreads,
        int parallelThreshold,
        boolean budgetedIngredientFilter,
        boolean parallelVanillaRecipes,
        boolean asyncStartup,
        Set<String> mainThreadPluginIds,
        boolean compactRecipeIndex,
        boolean budgetedPublication,
        boolean frameSlackScheduling,
        boolean overlappedExtraction,
        boolean backgroundSort,
        Set<String> parallelRecipePlugins,
        boolean adaptiveScheduling,
        int ingredientFilterBudgetMs,
        int ingredientFilterChunkSize
    ) {
    }
}

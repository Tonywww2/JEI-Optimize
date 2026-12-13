package com.tonywww.jeioptimize.integration;

import com.tonywww.jeioptimize.JeiOptimize;
import com.tonywww.jeioptimize.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.index.AsyncIngredientFilterBuilder;
import com.tonywww.jeioptimize.index.TooltipFilterBuild;
import com.tonywww.jeioptimize.index.TooltipSearchShadow;
import com.tonywww.jeioptimize.instrumentation.JeiMemoryDiagnostics;
import com.tonywww.jeioptimize.instrumentation.JeiOptDiagnostics;
import com.tonywww.jeioptimize.instrumentation.JeiPluginCallContext;
import com.tonywww.jeioptimize.recipe.BrewingRecipeIndex;
import com.tonywww.jeioptimize.recipe.JeiRecipeGenerationLimiter;
import com.tonywww.jeioptimize.runtime.JeiOptCacheScope;
import com.tonywww.jeioptimize.runtime.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.runtime.JeiOptExecutors;
import com.tonywww.jeioptimize.runtime.JeiOptFilterBootstrap;
import com.tonywww.jeioptimize.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.runtime.JeiOptStartupProgressState;

/** Coordinates generation cleanup and runtime-finalization diagnostics around JEI startup. */
public final class JeiOptStartupDriver {
    private JeiOptStartupDriver() {
    }

    public static void onJeiStarting() {
        clearRuntimeWork();
        JeiOptExecutors.configureWorkerThreads(JeiOptFeatureFlags.workerThreads());
        JeiMemoryDiagnostics.begin(JeiOptRuntimeState.currentGeneration());
    }

    public static void onRuntimeAvailable() {
        if (!JeiOptFeatureFlags.enabled()) {
            return;
        }
        try {
            JeiOptDiagnostics.reportRegistrationCounts();
            int workerThreads = JeiOptFeatureFlags.workerThreads();
            JeiOptimize.LOGGER.info(
                "JEI Optimize worker configuration: {} threads, recipe warmup threshold {}, budgetedIngredientFilter={}",
                workerThreads,
                JeiOptFeatureFlags.parallelThreshold(),
                JeiOptFeatureFlags.budgetedIngredientFilter()
            );
        } catch (RuntimeException | LinkageError e) {
            JeiOptimize.LOGGER.warn("JEI Optimize runtime finalization failed; JEI baseline remains active", e);
        }
    }

    public static void onResourceReload() {
        JeiOptFilterBootstrap.resourcesChanged();
        clearResourceCaches();
    }

    private static void clearResourceCaches() {
        JeiOptCacheScope.clear();
        CelestialForgeReinforceCache.clear();
        ProductiveTreesStripperToolCache.clear();
        SfmFallingAnvilCache.clear();
    }

    public static void onRuntimeUnavailable() {
        onJeiStopping();
    }

    public static void onJeiStopping() {
        JeiMemoryDiagnostics.finish("stopped");
        long generation = JeiOptRuntimeState.currentGeneration();
        boolean cancelledStartup = JeiOptExecutors.cancelJeiStart();
        try {
            JeiOptStartupProgressState.cancel(generation);
            JeiOptRuntimeState.invalidate();
            clearRuntimeWork();
            if (cancelledStartup) {
                JeiOptimize.LOGGER.info(
                    "JEI Optimize cancelled the in-progress JEI startup because the client disconnected or its world stopped."
                );
            }
        } catch (RuntimeException | LinkageError e) {
            JeiOptimize.LOGGER.warn("JEI Optimize failed to tear down runtime state", e);
        }
    }

    private static void clearRuntimeWork() {
        AsyncIngredientFilterBuilder.cancelInFlight();
        TooltipFilterBuild.cancelAll();
        TooltipSearchShadow.cancelAll();
        JeiRecipeGenerationLimiter.clearAll();
        BrewingRecipeIndex.clear();
        JeiPluginCallContext.clearCounts();
        clearResourceCaches();
        CelestialForgeReinforceInputPool.clear();
        EmbersDawnstoneAnvilCompactor.clear();
        IronFurnacesGeneratorCompactor.clear();
        IronsSpellsRecipeCompactor.clear();
        SfmFallingAnvilRepresentativeLimiter.clear();
        UltimateCarWorkshopCompactor.clear();
        JeiOptFilterBootstrap.clear();
        JeiOptClientTickQueue.clear();
        JeiOptExecutors.shutdownWorkerExecutor();
    }
}

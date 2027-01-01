package com.tonywww.jeioptimize.platform.jei.client;

import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;
import com.tonywww.jeioptimize.compat.celestialforge.CelestialForgeReinforceCache;
import com.tonywww.jeioptimize.compat.embers.client.EmbersDawnstoneAnvilCompactor;
import com.tonywww.jeioptimize.compat.ironfurnaces.client.IronFurnacesGeneratorCompactor;
import com.tonywww.jeioptimize.compat.irons.IronsSpellsRecipeCompactor;
import com.tonywww.jeioptimize.compat.productivetrees.client.ProductiveTreesStripperToolCache;
import com.tonywww.jeioptimize.compat.sfm.client.SfmFallingAnvilCache;
import com.tonywww.jeioptimize.compat.sfm.client.SfmFallingAnvilRepresentativeLimiter;
import com.tonywww.jeioptimize.compat.ultimatecar.client.UltimateCarWorkshopCompactor;
import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.JeiMemoryDiagnostics;
import com.tonywww.jeioptimize.core.diagnostics.client.JeiOptStartupDiagnostics;
import com.tonywww.jeioptimize.core.index.client.AsyncIngredientFilterBuilder;
import com.tonywww.jeioptimize.core.index.client.TooltipFilterBuild;
import com.tonywww.jeioptimize.core.index.client.TooltipSearchShadow;
import com.tonywww.jeioptimize.core.publication.client.JeiOptRuntimePublication;
import com.tonywww.jeioptimize.core.publication.client.InitialIngredientOrder;
import com.tonywww.jeioptimize.core.publication.client.JeiOptFilterBootstrap;
import com.tonywww.jeioptimize.core.recipe.JeiRecipeGenerationLimiter;
import com.tonywww.jeioptimize.core.recipe.client.BrewingRecipeIndex;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.JeiOptStartupProgressState;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptCacheScope;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.diagnostics.client.JeiPluginCallContext;
import net.minecraft.client.Minecraft;

/** Owns the JEI startup sequence, cancellation and cleanup for the current generation. */
public final class JeiOptStartupDriver {
    private JeiOptStartupDriver() {
    }

    /** Returns true if the caller should skip the original invocation. The worker reenters start once. */
    public static boolean startAsyncIfSupported(Runnable start) {
        if (JeiOptExecutors.isJeiStartThread()) {
            JeiOptExecutors.checkJeiStartActive();
            return false;
        }
        if (!JeiOptFeatureFlags.enabled()) {
            return false;
        }
        long previous = JeiOptRuntimeState.currentGeneration();
        JeiOptRuntimePublication.cancelDelivery(previous);
        if (!JeiOptRuntimeState.isCurrent(previous)) {
            return true;
        }
        long generation = JeiOptRuntimeState.beginStart();
        if (!JeiOptRuntimeState.isCurrent(generation)) {
            return true;
        }
        onJeiStarting();
        if (!JeiOptRuntimeState.isCurrent(generation)) {
            return true;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (!JeiOptFeatureFlags.asyncStartup() || !minecraft.isSameThread()) {
            return false;
        }
        if (ClientPluginStages.foreignOwner()) {
            ModInfo.LOGGER.warn("JET leaves JEI startup to the existing dispatcher because exclusive ownership is unavailable");
            return false;
        }
        JeiOptFilterBootstrap.begin(generation);
        if (!JeiOptRuntimeState.isCurrent(generation)) {
            return true;
        }
        JeiOptStartupProgressState.begin(generation);
        ModInfo.LOGGER.info("JEI Optimize: running JEI startup on a background thread; the render thread stays "
            + "responsive and JEI overlays appear when startup finishes.");
        JeiOptExecutors.runJeiStartAsync(generation, () -> {
            try {
                try {
                    start.run();
                } finally {
                    if (JeiOptCompatibilityState.hasCandidateConsumer()) {
                        com.tonywww.jeioptimize.platform.compat.candidates.ItemCandidates.clear(generation);
                    }
                    InitialIngredientOrder.clear(generation);
                    com.tonywww.jeioptimize.platform.index.client.OverlappedSearchText.clear(generation);
                }
                JeiOptStartupProgressState.markRuntimeComplete(generation);
            } catch (Throwable failure) {
                JeiOptStartupDiagnostics.cancelTiming(generation);
                boolean cancelled = JeiOptExecutors.isJeiStartCancellation(failure)
                    || !JeiOptRuntimeState.isCurrent(generation);
                JeiMemoryDiagnostics.finish(generation, cancelled ? "cancelled" : "failed");
                JeiOptStartupProgressState.cancel(generation);
                if (cancelled) {
                    ModInfo.LOGGER.info("JEI Optimize stopped a cancelled JEI startup before runtime publication.");
                } else {
                    ModInfo.LOGGER.error("JEI failed to start on the background thread", failure);
                }
                minecraft.execute(() -> {
                    if (JeiOptRuntimeState.isCurrent(generation)) {
                        onJeiStopping();
                        if (!cancelled) {
                            throw new RuntimeException("JEI failed to start", failure);
                        }
                    }
                });
            }
        });
        return true;
    }

    public static void onJeiStarting() {
        long generation = JeiOptRuntimeState.currentGeneration();
        clearRuntimeWork(generation);
        if (JeiOptRuntimeState.isCurrent(generation)) {
            JeiOptExecutors.configureWorkerThreads(JeiOptFeatureFlags.workerThreads());
            if (StartupTrace.ENABLED) StartupTrace.start(generation);
            JeiOptStartupDiagnostics.starting(generation);
        }
    }

    public static void onJeiStarted() {
        JeiMemoryDiagnostics.finish(JeiOptExecutors.currentJeiStartGeneration(), "started");
    }

    public static void onRuntimeAvailable() {
        JeiOptStartupDiagnostics.onRuntimeAvailable();
    }

    public static void onResourceReload() {
        ResourceRevision.advance();
        Cleanup cleanup = new Cleanup(JeiOptRuntimeState.currentGeneration());
        clearResourceCaches(cleanup);
        cleanup.report();
    }

    private static void clearResourceCaches(Cleanup cleanup) {
        cleanup.run(JeiOptCacheScope::clear);
        cleanup.run(CelestialForgeReinforceCache::clear);
        cleanup.run(ProductiveTreesStripperToolCache::clear);
        cleanup.run(SfmFallingAnvilCache::clear);
    }

    public static void onRuntimeUnavailable() {
        if (!JeiOptRuntimePublication.unwinding()) {
            onJeiStopping();
        }
    }

    public static void onJeiStopping() {
        long generation = JeiOptRuntimeState.currentGeneration();
        JeiOptRuntimePublication.cancelDelivery(generation);
        if (!JeiOptRuntimeState.isCurrent(generation)) {
            return;
        }
        boolean cancelledStartup = JeiOptExecutors.cancelJeiStart();
        Cleanup cleanup = new Cleanup(generation);
        if (StartupTrace.ENABLED) cleanup.run(() -> StartupTrace.finish(generation, false));
        cleanup.run(() -> InitialIngredientOrder.clear(generation));
        cleanup.run(() -> JeiMemoryDiagnostics.finish(generation, "stopped"));
        cleanup.run(() -> JeiOptStartupProgressState.cancel(generation));
        if (JeiOptRuntimeState.isCurrent(generation)) {
            clearRuntimeWork(JeiOptRuntimeState.invalidateAndGetGeneration());
        }
        cleanup.report();
        if (cancelledStartup) {
            ModInfo.LOGGER.info(
                "JEI Optimize cancelled the in-progress JEI startup because the client disconnected or its world stopped.");
        }
    }

    private static void clearRuntimeWork(long generation) {
        Cleanup cleanup = new Cleanup(generation);
        cleanup.run(() -> com.tonywww.jeioptimize.platform.index.client.OverlappedSearchText.clear(generation));
        cleanup.run(AsyncIngredientFilterBuilder::cancelInFlight);
        cleanup.run(TooltipFilterBuild::cancelAll);
        cleanup.run(TooltipSearchShadow::cancelAll);
        cleanup.run(JeiRecipeGenerationLimiter::clearAll);
        cleanup.run(BrewingRecipeIndex::clear);
        cleanup.run(JeiPluginCallContext::clearCounts);
        clearResourceCaches(cleanup);
        cleanup.run(EmbersDawnstoneAnvilCompactor::clear);
        cleanup.run(IronFurnacesGeneratorCompactor::clear);
        cleanup.run(IronsSpellsRecipeCompactor::clear);
        cleanup.run(SfmFallingAnvilRepresentativeLimiter::clear);
        cleanup.run(UltimateCarWorkshopCompactor::clear);
        cleanup.run(JeiOptFilterBootstrap::clear);
        cleanup.run(JeiOptClientTickQueue::clear);
        cleanup.run(JeiOptExecutors::shutdownWorkerExecutor);
        cleanup.report();
    }

    /** Cancellation handlers can reenter startup. Never tear down a replacement generation. */
    private static final class Cleanup {
        private final long generation;
        private Throwable failure;

        private Cleanup(long generation) {
            this.generation = generation;
        }

        private void run(Runnable action) {
            if (!JeiOptRuntimeState.isCurrent(generation)) {
                return;
            }
            try {
                action.run();
            } catch (RuntimeException | LinkageError error) {
                if (failure == null) {
                    failure = error;
                } else if (failure != error) {
                    failure.addSuppressed(error);
                }
            }
        }

        private void report() {
            if (failure != null) {
                ModInfo.LOGGER.warn("JEI Optimize cleanup encountered errors in generation {}", generation, failure);
            }
        }
    }
}

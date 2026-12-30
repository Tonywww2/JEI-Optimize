package com.tonywww.jeioptimize.runtime;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.instrumentation.JeiOptStartupDiagnostics;

import java.util.Objects;

public final class JeiOptRuntimePublication {
    private JeiOptRuntimePublication() {}

    public static void deferCallbacks(long generation, Runnable callbacks) {
        var actions = JeiOptExecutors.startActions();
        JeiOptExecutors.checkJeiStartGeneration(generation);
        if (actions.callbacks != null) {
            throw new IllegalStateException("JEI runtime callbacks are already pending publication");
        }
        actions.callbacks = Objects.requireNonNull(callbacks, "callbacks");
    }

    /** Modern JEI installs the runtime and marks the starter running at two separate call sites. */
    public static void deferInstallation(Runnable install) {
        var actions = JeiOptExecutors.startActions();
        if (actions.callbacks == null || actions.install != null) {
            throw new IllegalStateException("Unexpected JEI runtime installation order");
        }
        actions.install = Objects.requireNonNull(install, "install");
    }

    public static void publishDeferredInstallation() {
        Runnable install = JeiOptExecutors.startActions().install;
        if (install == null) {
            throw new IllegalStateException("JEI runtime publication was not captured");
        }
        runCallbacksAndPublish(install);
    }

    public static void runCallbacksAndPublish(Runnable publication) {
        Objects.requireNonNull(publication, "publication");
        if (!JeiOptExecutors.isJeiStartThread()) {
            JeiOptExecutors.runOnMainThreadAndWait(publication);
            return;
        }
        JeiOptFilterBootstrap.awaitBuilds();
        long generation = JeiOptExecutors.currentJeiStartGeneration();
        var actions = JeiOptExecutors.startActions();
        Runnable callbacks = actions.callbacks;
        actions.clear();
        if (callbacks == null) {
            throw new IllegalStateException("JEI runtime callbacks were not captured");
        }
        JeiOptExecutors.runOnMainThreadAndWait(() -> {
            int refreshed = JeiOptUiRefreshBatch.runAndPublish(callbacks, publication,
                () -> JeiOptRuntimeState.isCurrent(generation));
            JeiOptExecutors.checkJeiStartGeneration(generation);
            ModInfo.LOGGER.info("JEI startup layout notifications coalesced: generation={}, refreshedGrids={}",
                generation, refreshed);
            JeiOptStartupDiagnostics.runtimePublished();
        });
    }

    public static void clearPendingCallbacks() {
        if (JeiOptExecutors.isJeiStartThread()) {
            JeiOptExecutors.startActions().clear();
        }
    }
}

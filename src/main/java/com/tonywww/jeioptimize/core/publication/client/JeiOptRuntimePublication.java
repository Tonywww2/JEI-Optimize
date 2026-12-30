package com.tonywww.jeioptimize.core.publication.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.diagnostics.client.JeiOptStartupDiagnostics;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;

import java.util.Objects;

public final class JeiOptRuntimePublication {
    private JeiOptRuntimePublication() {}

    public static void deferCallbacks(long generation, Runnable callbacks) {
        JeiOptExecutors.deferStartCallbacks(generation, callbacks);
    }

    /** Modern JEI installs the runtime and marks the starter running at two separate call sites. */
    public static void deferInstallation(Runnable install) {
        JeiOptExecutors.deferStartInstallation(install);
    }

    public static void publishDeferredInstallation() {
        Runnable install = JeiOptExecutors.pendingInstallation();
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
        Runnable callbacks = JeiOptExecutors.takeStartCallbacks();
        if (callbacks == null) {
            throw new IllegalStateException("JEI runtime callbacks were not captured");
        }
        JeiOptExecutors.runOnMainThreadAndWait(() -> {
            try (var phase = StartupProfile.phase("publication")) {
                int refreshed = JeiOptUiRefreshBatch.runAndPublish(callbacks, publication,
                    () -> JeiOptRuntimeState.isCurrent(generation));
                JeiOptExecutors.checkJeiStartGeneration(generation);
                ModInfo.LOGGER.info("JEI startup layout notifications coalesced: generation={}, refreshedGrids={}",
                    generation, refreshed);
                JeiOptStartupDiagnostics.runtimePublished();
            }
        });
    }

    public static void clearPendingCallbacks() {
        if (JeiOptExecutors.isJeiStartThread()) {
            JeiOptExecutors.clearStartActions();
        }
    }
}

package com.tonywww.jeioptimize.core.publication.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.client.JeiOptStartupDiagnostics;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.JeiOptStartupProgressState;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.runtime.client.ClientContext;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public final class JeiOptRuntimePublication {
    // Client thread only. A modern starter skips stop() until its running flag has been set.
    private record Partial(long generation, Runnable rollback) {}
    private static final ThreadLocal<Partial> PARTIAL = new ThreadLocal<>();
    private static final ThreadLocal<Boolean> UNWINDING = new ThreadLocal<>();

    static void beginDelivery(long generation, Runnable rollback) {
        if (rollback != null) {
            PARTIAL.set(new Partial(generation, rollback));
        }
    }

    static void installed(long generation) {
        Partial delivery = PARTIAL.get();
        if (delivery != null && delivery.generation == generation) {
            PARTIAL.remove();
        }
    }

    public static boolean unwinding() {
        return Boolean.TRUE.equals(UNWINDING.get());
    }

    public static void cancelDelivery(long generation) {
        Partial delivery = PARTIAL.get();
        if (delivery == null || delivery.generation != generation) {
            return;
        }
        PARTIAL.remove();
        UNWINDING.set(true);
        try {
            delivery.rollback.run();
        } catch (RuntimeException | LinkageError failure) {
            ModInfo.LOGGER.warn("Partial JEI runtime teardown failed", failure);
        } finally {
            UNWINDING.remove();
        }
    }

    private JeiOptRuntimePublication() {}

    public static void deferCallbacks(long generation, Runnable callbacks) {
        JeiOptExecutors.deferStartCallbacks(generation, callbacks);
    }

    public static <T> void deferPlugins(long generation, List<T> plugins, int atomicFrom,
        Consumer<List<T>> call, Runnable rollback) {
        deferCallbacks(generation, JeiOptFeatureFlags.budgetedPublication() && !plugins.isEmpty()
            ? new Callbacks<>(List.copyOf(plugins), atomicFrom, call, rollback) : () -> call.accept(plugins));
    }

    private record Callbacks<T>(List<T> plugins, int atomicFrom,
        Consumer<List<T>> call, Runnable rollback) implements Runnable {
        @Override public void run() {
            call.accept(plugins);
        }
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
        StartupProfile.mark("filter-builds-complete");
        long generation = JeiOptExecutors.currentJeiStartGeneration();
        Runnable callbacks = JeiOptExecutors.takeStartCallbacks();
        if (callbacks == null) {
            throw new IllegalStateException("JEI runtime callbacks were not captured");
        }
        if (callbacks instanceof Callbacks<?> grouped) {
            publishInSlices(generation, grouped, publication);
            return;
        }
        JeiOptExecutors.runOnMainThreadAndWait(() -> {
            try (var phase = StartupProfile.phase("publication")) {
                int refreshed = JeiOptUiRefreshBatch.runAndPublish(() -> {
                    callbacks.run();
                    StartupProfile.mark("callbacks-complete");
                }, publication,
                    () -> JeiOptRuntimeState.isCurrent(generation));
                JeiOptExecutors.checkJeiStartGeneration(generation);
                ModInfo.LOGGER.info("JEI startup layout notifications coalesced: generation={}, refreshedGrids={}",
                    generation, refreshed);
                JeiOptStartupDiagnostics.runtimePublished();
            }
        });
    }

    private static <T> void publishInSlices(long generation, Callbacks<T> callbacks, Runnable install) {
        var done = new CompletableFuture<Void>();
        JeiOptRuntimeState.track(generation, done);
        try {
            JeiOptExecutors.runOnMainThreadAndWait(() -> {
                Object connection = ClientContext.connection();
                var batch = new JeiOptUiRefreshBatch();
                int total = callbacks.plugins.size();
                JeiOptStartupProgressState.runtimeCallbacks(generation, 0, total);
                // Plugins may assume tick-phase state. Only indexing may use the pre-limiter hook.
                JeiOptClientTickQueue.enqueue(generation, done, "runtime", new java.util.function.BooleanSupplier() {
                    private int offset;
                    private int slices;

                    private boolean current() {
                        return !done.isDone() && JeiOptRuntimeState.isCurrent(generation)
                            && ClientContext.connection() == connection;
                    }

                    private void check() {
                        if (!current()) {
                            throw new CancellationException("JEI runtime publication cancelled");
                        }
                    }

                    @Override public boolean getAsBoolean() {
                        check();
                        long now = System.nanoTime();
                        boolean atomic = offset >= callbacks.atomicFrom;
                        long budget = JeiOptClientTickQueue.callbackBudget(now, atomic);
                        if (budget == 0L) return false;
                        try (var phase = StartupProfile.phase("publication")) {
                            if (phase != null) {
                                phase.frameId = JeiOptClientTickQueue.frameId();
                                phase.budgetNs = budget;
                            }
                            if (offset == 0) {
                                beginDelivery(generation, callbacks.rollback);
                            }
                            if (offset < total) {
                                int start = offset;
                                long deadline = now + budget;
                                try (var timing = StartupProfile.phase("runtime-callbacks")) {
                                    int end = atomic ? total : callbacks.atomicFrom;
                                    batch.within(() -> offset += RuntimePluginSlice.dispatch(
                                        callbacks.plugins.subList(start, end), callbacks.call, () -> {
                                            check();
                                            return atomic || deadline - System.nanoTime() > 0;
                                        }));
                                    if (timing != null) {
                                        timing.count = offset - start;
                                        JeiOptClientTickQueue.processed(timing.count);
                                    }
                                }
                                check();
                                slices++;
                                JeiOptStartupProgressState.runtimeCallbacks(generation, offset, total);
                                if (offset < total) {
                                    return false;
                                }
                            }
                            StartupProfile.mark("callbacks-complete");
                            try (var timing = StartupProfile.phase("runtime-install")) {
                                batch.within(install);
                                installed(generation);
                            }
                            check();
                            int refreshed;
                            try (var timing = StartupProfile.phase("runtime-refresh")) {
                                refreshed = batch.flush(this::current);
                            }
                            check();
                            ModInfo.LOGGER.info("JEI startup layout notifications coalesced: generation={}, "
                                + "refreshedGrids={}, callbacks={}, slices={}, {}", generation, refreshed,
                                total, slices, JeiOptClientTickQueue.frameSummary());
                            JeiOptStartupDiagnostics.runtimePublished();
                        } catch (Throwable failure) {
                            cancelDelivery(generation);
                            done.completeExceptionally(failure);
                            return true;
                        }
                        done.complete(null);
                        return true;
                    }
                });
            });
            JeiOptExecutors.awaitJeiStartTask(done);
        } finally {
            done.cancel(false);
        }
    }

    public static void clearPendingCallbacks() {
        if (JeiOptExecutors.isJeiStartThread()) {
            JeiOptExecutors.clearStartActions();
        }
    }
}

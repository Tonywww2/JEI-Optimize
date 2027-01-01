package com.tonywww.jeioptimize.core.publication.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.index.client.DeferredNativeSearchStorage;
import com.tonywww.jeioptimize.platform.index.client.DeferredNativeSearchStorage.Detached;
import com.tonywww.jeioptimize.platform.index.client.DeferredNativeSearchStorage.Ready;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;

/** One exclusive writer for all frozen native indexes. Never wait for a worker on the client. */
final class NativeSealBatch {
    private static final boolean ENABLED = !Boolean.getBoolean("jet.disableNextGeneration")
        && !Boolean.getBoolean("jet.disableNativeSealWorker");
    private final long generation;
    private final CompletableFuture<Boolean> audit;

    private NativeSealBatch(long generation, Class<?> type) {
        this.generation = generation;
        this.audit = JeiOptExecutors.supplyAsync(() -> DeferredNativeSearchStorage.audited(type));
        JeiOptRuntimeState.track(generation, audit);
    }

    /** Verify the implementation in parallel with extraction, before any ownership transfer. */
    static NativeSealBatch prepare(long generation, List<DeferredNativeSearchStorage> stores, int elements) {
        if (!ENABLED || stores.isEmpty() || elements < 4096 || !JeiOptRuntimeState.isCurrent(generation)
            || Runtime.getRuntime().availableProcessors() < 3 || !hasMemory()) return null;
        Class<?> type = stores.get(0).builderClass();
        if (type == null || stores.stream().anyMatch(s -> s.builderClass() != type)) return null;
        try {
            return new NativeSealBatch(generation, type);
        } catch (RuntimeException | LinkageError unavailable) {
            ModInfo.LOGGER.debug("Cannot schedule native index verification", unavailable);
            return null;
        }
    }

    private static boolean hasMemory() {
        Runtime vm = Runtime.getRuntime();
        return vm.maxMemory() - vm.totalMemory() + vm.freeMemory() >= 256L * 1024 * 1024;
    }

    /** Null is returned only before handoff. All later failures use the existing full rebuild path. */
    <T> CompletableFuture<T> start(T search, List<DeferredNativeSearchStorage> stores) {
        if (!audit.isDone() || audit.isCompletedExceptionally() || !audit.getNow(false) || !hasMemory()
            || stores.stream().noneMatch(s -> s.entries() > 8192)) return null;
        if (!JeiOptRuntimeState.isCurrent(generation)) throw new CancellationException();
        var result = new CompletableFuture<T>();
        JeiOptRuntimeState.track(generation, result);
        try {
            var inputs = stores.stream().map(DeferredNativeSearchStorage::detach).toList();
            long start = System.nanoTime();
            var job = JeiOptExecutors.supplyAsync(() -> seal(generation, inputs));
            JeiOptRuntimeState.track(generation, job);
            result.whenComplete((value, error) -> {
                if (error != null) job.cancel(false);
            });
            job.whenComplete((indexes, failure) -> {
                if (result.isDone()) return;
                if (!JeiOptRuntimeState.isCurrent(generation)) {
                    result.cancel(false);
                    return;
                }
                // The continuation may install a filter and notify listeners. Only run it at a normal tick.
                JeiOptClientTickQueue.enqueue(generation, result, "seal-publish", () -> {
                    if (failure != null) {
                        result.completeExceptionally(failure);
                        return true;
                    }
                    try (var phase = StartupProfile.phase("seal-install")) {
                        if (phase != null) phase.count = indexes.size();
                        for (int i = 0; i < indexes.size(); i++) {
                            if (result.isDone() || !JeiOptRuntimeState.isCurrent(generation)) {
                                result.cancel(false);
                                return true;
                            }
                            stores.get(i).install(indexes.get(i));
                        }
                    }
                    ModInfo.LOGGER.info("JEI native builders sealed on worker: generation={}, builders={}, handoffMs={}",
                        generation, indexes.size(), (System.nanoTime() - start) / 1_000_000L);
                    result.complete(search);
                    return true;
                });
            });
        } catch (RuntimeException | LinkageError failure) {
            result.completeExceptionally(failure);
        }
        return result;
    }

    private static List<Ready> seal(long generation, List<Detached> inputs) {
        List<Ready> output = new ArrayList<>(inputs.size());
        for (Detached input : inputs) {
            if (!JeiOptRuntimeState.isCurrent(generation) || Thread.currentThread().isInterrupted()) {
                throw new CancellationException();
            }
            try (var phase = StartupProfile.phase("seal")) {
                if (phase != null) {
                    phase.detail = "BakedSubstringIndexBuilder (worker)";
                    phase.count = input.entries();
                }
                output.add(input.seal());
            }
        }
        return output;
    }
}

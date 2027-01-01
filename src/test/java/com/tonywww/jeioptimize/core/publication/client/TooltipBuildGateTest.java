package com.tonywww.jeioptimize.core.publication.client;

import com.tonywww.jeioptimize.core.runtime.JeiOptStartupProgressState;
import com.tonywww.jeioptimize.core.runtime.JeiOptTooltipCache;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;

import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public final class TooltipBuildGateTest {
    private static void verifySlices() {
        var stopped = new StringBuilder();
        JeiOptRuntimePublication.beginDelivery(4, () -> {
            check(JeiOptRuntimePublication.unwinding(), "partial teardown only");
            stopped.append("stop");
            JeiOptRuntimePublication.cancelDelivery(4);
        });
        JeiOptRuntimePublication.cancelDelivery(3);
        check(stopped.isEmpty(), "old stop cannot cancel replacement");
        JeiOptRuntimePublication.cancelDelivery(4);
        JeiOptRuntimePublication.cancelDelivery(4);
        JeiOptRuntimePublication.beginDelivery(5, () -> stopped.append("duplicate"));
        JeiOptRuntimePublication.installed(5);
        JeiOptRuntimePublication.cancelDelivery(5);
        check("stop".contentEquals(stopped) && !JeiOptRuntimePublication.unwinding(), "stop once before installation");
        var batch = new JeiOptUiRefreshBatch();
        var order = new StringBuilder();
        Object grid = new Object();
        var plugins = List.of("a", "b", "c");
        for (int i = 0; i < plugins.size(); i++) {
            var remaining = plugins.subList(i, plugins.size());
            batch.within(() -> {
                int count = RuntimePluginSlice.dispatch(remaining, group -> {
                    var iterator = ((RuntimePluginSlice<?>) group).limit(group.iterator());
                    while (iterator.hasNext()) {
                        order.append(iterator.next());
                        JeiOptUiRefreshBatch.defer(grid, () -> order.append("!"));
                    }
                }, () -> false);
                check(count == 1, "one callback when out of budget");
            });
            check(!JeiOptUiRefreshBatch.defer(grid, () -> {}), "no capture between frames");
        }
        check(RuntimePluginSlice.dispatch(plugins, group -> group.forEach(order::append), () -> false) == 3,
            "no replay if the caller bypasses the mixin");
        check(batch.flush(() -> true) == 1 && "abcabc!".contentEquals(order), "ordered callbacks and one refresh");
    }

    public static void main(String[] arguments) {
        var snapshot = new String[]{"c", "a", "b"};
        long[] keys = {1, 2, 0};
        check(List.of("a", "c").equals(InitialIngredientOrder.rebind(snapshot, keys, List.of("c", "a"),
            String::compareTo)), "reuse permutation after visibility changes");
        check(InitialIngredientOrder.rebind(snapshot, keys, List.of("c", new String("a")), String::compareTo) == null,
            "reject replaced element");
        check(InitialIngredientOrder.rebind(snapshot, keys, List.of("c", "a"), (a, b) -> 0) == null,
            "reject unstable ties");
        var repeated = new String[] {"a", "a", "b"};
        check(List.of("a", "a", "b").equals(InitialIngredientOrder.rebind(repeated, new long[]{0, 1, 2},
            List.of(repeated), String::compareTo)), "retain all occurrences of the same object");
        for (long[] invalid : List.of(new long[]{1, 0, 2}, new long[]{0, 0, 2}, new long[]{0, 2},
            new long[]{0, -1, 2}, new long[]{0, 1, 3})) {
            check(InitialIngredientOrder.rebind(repeated, invalid, List.of(repeated), String::compareTo) == null,
                "corrupt permutation or changed tie order");
        }
        check(InitialIngredientOrder.rebind(repeated, new long[]{0, 2, 2}, List.of("a"), String::compareTo) == null,
            "even hidden duplicates invalidate the proposal");
        verifySlices();
        verifyPublicationProgress();
        verifyPublicationReentry();
        verifySearchFailurePolicy();
        JeiOptFilterBuildGate gate = new JeiOptFilterBuildGate();
        gate.begin(1);
        check(!gate.hasNewBuilds(), "ordinary plugin callbacks need no wait");
        CompletableFuture<Void> capture = new CompletableFuture<>();
        CompletableFuture<Void> publication = new CompletableFuture<>();
        check(gate.register(1, capture) && gate.register(1, publication), "register");
        check(gate.hasNewBuilds(), "wait after the registering plugin's timer stops");
        CompletableFuture<Void> completion = gate.completion(1);
        check(!gate.hasNewBuilds(), "later plugins do not repeat the wait");
        capture.complete(null);
        check(!completion.isDone(), "capture is not publication");
        publication.complete(null);
        check(completion.isDone() && !completion.isCompletedExceptionally(), "full completion");
        gate.begin(2);
        CompletableFuture<Void> failing = new CompletableFuture<>();
        gate.register(2, failing);
        failing.completeExceptionally(new IllegalStateException("test"));
        check(gate.completion(1).isCancelled() && gate.hasNewBuilds(), "stale waits cannot consume new work");
        check(gate.completion(2).isCompletedExceptionally(), "failure must propagate");
        check(!gate.hasNewBuilds(), "failed build is not attributed to each subsequent plugin");
        check(gate.completion(2).isCompletedExceptionally(), "publication recheck cannot forget failed build");
        gate.begin(3);
        CompletableFuture<Void> old = new CompletableFuture<>();
        gate.register(3, old);
        CompletableFuture<Boolean> callbackHoldsLock = new CompletableFuture<>();
        old.whenComplete((v, e) -> callbackHoldsLock.complete(Thread.holdsLock(gate)));
        CompletableFuture<Void> oldCompletion = gate.completion(3);
        gate.begin(4);
        check(Boolean.FALSE.equals(callbackHoldsLock.getNow(null)), "cancel callbacks run outside the gate lock");
        check(old.isCancelled() && oldCompletion.isCompletedExceptionally(), "cancel old generation");
        CompletableFuture<Void> stale = new CompletableFuture<>();
        check(!gate.register(3, stale) && stale.isCancelled(), "reject stale registration");
        check(!gate.hasNewBuilds(), "stale registration cannot trigger a wait");
        check(gate.completion(3).isCancelled(), "reject stale wait");
        check(!old.complete(null), "late result cannot revive old build");
        gate.clear();
        check(gate.completion(4).isCancelled(), "clear");
        JeiOptTooltipCache disabled = new JeiOptTooltipCache(0);
        disabled.put(0, new java.util.AbstractList<>() {
            @Override public int size() { return 1; }
            @Override public String get(int index) { throw new AssertionError("disabled cache reads text"); }
        });
        check(disabled.get(0) == null && disabled.weight() == 0, "disabled cache bypasses accounting");
        JeiOptTooltipCache cache = new JeiOptTooltipCache(200);
        cache.put(0, java.util.List.of());
        check(cache.get(0) != null && cache.get(0).isEmpty(), "cached empty is not a miss");
        cache.put(1, java.util.List.of("first"));
        cache.put(1, java.util.List.of("replacement"));
        check(cache.get(1).equals(java.util.List.of("first")), "build snapshot is stable");
        cache.put(2, java.util.List.of("over budget"));
        check(cache.get(2) == null && cache.weight() <= 200, "bounded cache bypass");
        cache.clear();
        check(cache.get(0) == null && cache.weight() == 0, "cache teardown");
        verifyInactiveProgress();
        System.out.println("TooltipBuildGateTest passed");
    }

    private static void verifyPublicationReentry() {
        long revision = ResourceRevision.current();
        var steps = new java.util.ArrayList<String>();
        JeiOptFilterBootstrap.installFilter(() -> {}, ResourceRevision::advance,
            () -> revision != ResourceRevision.current(), () -> steps.add("rebuild"), () -> steps.add("refresh"));
        check(steps.equals(List.of("rebuild", "refresh")), "reload inside installation rebuilds before refresh");
        steps.clear();
        try {
            JeiOptFilterBootstrap.installFilter(() -> {
                if (!steps.isEmpty()) {
                    throw new CancellationException("disconnect");
                }
            }, () -> steps.add("installed"), () -> true, () -> steps.add("rebuild"), () -> steps.add("refresh"));
            throw new AssertionError("stale publication completed");
        } catch (CancellationException expected) {
            check(steps.equals(List.of("installed")), "do not touch the old connection after reentrant stop");
        }
    }

    private static void verifySearchFailurePolicy() {
        check(JeiOptFilterBootstrap.recoverableFailure(null) == null, "no fallback on success");
        var writerFailure = new IllegalStateException("writer");
        var missingMethod = new NoSuchMethodError("runtime search backend");
        check(JeiOptFilterBootstrap.recoverableFailure(new CompletionException(writerFailure)) == writerFailure
            && JeiOptFilterBootstrap.recoverableFailure(missingMethod) == missingMethod, "retry native construction");
        var cancelled = new CancellationException();
        try {
            JeiOptFilterBootstrap.recoverableFailure(new CompletionException(new CompletionException(cancelled)));
            throw new AssertionError("cancelled build retried");
        } catch (CancellationException expected) {
            check(expected == cancelled, "preserve original cancellation");
        }
        var fatal = new AssertionError("fatal");
        try {
            JeiOptFilterBootstrap.recoverableFailure(new CompletionException(fatal));
            throw new AssertionError("fatal error retried");
        } catch (AssertionError expected) {
            check(expected == fatal, "propagate non-linkage errors");
        }
    }

    private static void verifyInactiveProgress() {
        JeiOptStartupProgressState.begin(200);
        check(JeiOptStartupProgressState.blocksJeiInput(), "preparing blocks input");
        JeiOptStartupProgressState.registerBuild(200, 4, 50);
        JeiOptStartupProgressState.markRuntimeComplete(200);
        check(JeiOptStartupProgressState.blocksJeiInput(), "early runtime cannot hide the progress view");
        JeiOptStartupProgressState.markPublished(200);
        var idle = JeiOptStartupProgressState.snapshot();
        check(idle == JeiOptStartupProgressState.snapshot() && !idle.visible()
            && idle.totalIngredients() == 50 && idle.completedChunks() == 4, "reuse final counters");
        JeiOptStartupProgressState.begin(201);
        check(JeiOptStartupProgressState.snapshot().visible(), "new generation invalidates cached view");
        JeiOptStartupProgressState.cancel(201);
        var cancelled = JeiOptStartupProgressState.snapshot();
        check(cancelled == JeiOptStartupProgressState.snapshot() && cancelled.totalIngredients() == 0
            && !JeiOptStartupProgressState.blocksJeiInput(), "cancel releases input and clears counts");
    }

    private static void verifyPublicationProgress() {
        JeiOptStartupProgressState.begin(100);
        JeiOptStartupProgressState.registerBuild(100, 2, 1000);
        CompletableFuture<Void> installed = new CompletableFuture<>();
        JeiOptStartupProgressState.trackPublication(100, installed);
        CompletableFuture<Void> waiting = JeiOptStartupProgressState.publicationFuture(100);
        JeiOptStartupProgressState.markReady(100);
        check(!waiting.isDone(), "ready index must still wait for sealing and installation");
        IllegalStateException failure = new IllegalStateException("filter installation failed");
        installed.completeExceptionally(new CompletionException(failure));
        check(waiting.isDone(), "installation failure must release the runtime publication wait");
        try {
            waiting.join();
            throw new AssertionError("publication failure swallowed");
        } catch (CompletionException expected) {
            check(expected.getCause() == failure, "original publication failure retained");
        }
        JeiOptStartupProgressState.markChunkCompleted(100);
        JeiOptStartupProgressState.markReady(100);
        JeiOptStartupProgressState.markPublished(100);
        JeiOptStartupProgressState.markRuntimeComplete(100);
        check(!JeiOptStartupProgressState.registerBuild(100, 1, 1), "failed generation rejects new builds");
        check(!JeiOptStartupProgressState.snapshot().visible()
            && !JeiOptStartupProgressState.blocksJeiInput(), "late callbacks cannot revive failed progress");
        check(JeiOptStartupProgressState.publicationFuture(100) == waiting,
            "later runtime publication must still observe the failure");

        JeiOptStartupProgressState.begin(101);
        JeiOptStartupProgressState.registerBuild(101, 1, 1);
        CompletableFuture<Void> cancelledBuild = new CompletableFuture<>();
        CompletableFuture<Void> cancelledPublication = cancelledBuild.thenRun(() -> {});
        JeiOptStartupProgressState.trackPublication(101, cancelledPublication);
        CompletableFuture<Void> cancelledWait = JeiOptStartupProgressState.publicationFuture(101);
        cancelledBuild.cancel(false);
        check(cancelledWait.isCancelled(), "dependent build cancellation cancels the publication wait");
        try {
            cancelledWait.join();
            throw new AssertionError("cancelled publication accepted");
        } catch (CancellationException expected) {}
        JeiOptStartupProgressState.markReady(101);
        check(!JeiOptStartupProgressState.snapshot().visible(), "late ready cannot revive cancellation");

        JeiOptStartupProgressState.begin(102);
        JeiOptStartupProgressState.registerBuild(102, 1, 1);
        CompletableFuture<Void> oldPublication = new CompletableFuture<>();
        JeiOptStartupProgressState.trackPublication(102, oldPublication);
        CompletableFuture<Void> oldWait = JeiOptStartupProgressState.publicationFuture(102);
        JeiOptStartupProgressState.begin(103);
        JeiOptStartupProgressState.registerBuild(103, 1, 1);
        CompletableFuture<Void> currentPublication = new CompletableFuture<>();
        JeiOptStartupProgressState.trackPublication(103, currentPublication);
        CompletableFuture<Void> currentWait = JeiOptStartupProgressState.publicationFuture(103);
        check(oldWait.isCancelled(), "restart releases previous publication waiters");
        oldPublication.completeExceptionally(failure);
        check(!currentWait.isDone() && JeiOptStartupProgressState.snapshot().visible(),
            "stale publication failure cannot cancel a newer startup");
        JeiOptStartupProgressState.markReady(103);
        currentPublication.complete(null);
        check(currentWait.isDone() && !currentWait.isCompletedExceptionally(), "successful installation releases wait");
        check(JeiOptStartupProgressState.snapshot().stage() == JeiOptStartupProgressState.Stage.PUBLISHED,
            "runtime callbacks remain guarded until startup finishes");
        JeiOptStartupProgressState.markReady(103);
        check(JeiOptStartupProgressState.snapshot().stage() == JeiOptStartupProgressState.Stage.PUBLISHED,
            "late ready cannot regress publication");
        JeiOptStartupProgressState.markRuntimeComplete(103);
        JeiOptStartupProgressState.markReady(103);
        JeiOptStartupProgressState.markPublished(103);
        check(!JeiOptStartupProgressState.snapshot().visible(), "finished runtime stays hidden");

        JeiOptStartupProgressState.begin(104);
        JeiOptStartupProgressState.registerBuild(104, 1, 1);
        CompletableFuture<Void> alreadyFailed = CompletableFuture.failedFuture(failure);
        JeiOptStartupProgressState.trackPublication(104, alreadyFailed);
        check(JeiOptStartupProgressState.publicationFuture(104).isCompletedExceptionally(),
            "failure before observer registration also releases publication");
        JeiOptStartupProgressState.cancel(104);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

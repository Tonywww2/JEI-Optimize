package com.tonywww.jeioptimize.runtime;

import com.tonywww.jeioptimize.index.AsyncIngredientFilterBuilder;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;

public final class TooltipBuildGateTest {
    public static void main(String[] arguments) {
        verifyPublicationProgress();
        verifyIndependentBuilds();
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

    private static void verifyIndependentBuilds() {
        long generation = JeiOptRuntimeState.currentGeneration();
        JeiOptStartupProgressState.begin(generation);
        var gate = new JeiOptFilterBuildGate();
        gate.begin(generation);
        var first = emptyBuild(generation);
        var second = emptyBuild(generation);
        check(!first.isDone() && !second.isDone(), "one filter must not cancel another");
        check(emptyBuild(generation - 1).isCancelled(), "late request from retired startup is rejected");
        check(gate.register(generation, first) && gate.register(generation, second), "both builds registered");
        var all = gate.completion(generation);
        var firstInstalled = first.thenRun(() -> {});
        var secondInstalled = second.thenRun(() -> {});
        JeiOptStartupProgressState.trackPublication(generation, firstInstalled);
        JeiOptStartupProgressState.trackPublication(generation, secondInstalled);
        var waiter = JeiOptStartupProgressState.publicationFuture(generation);
        JeiOptClientTickQueue.drain(1, Long.MAX_VALUE);
        check(first.isDone() && !second.isDone() && !waiter.isDone() && !all.isDone(),
            "first installation does not release either barrier");
        JeiOptClientTickQueue.drain(1, Long.MAX_VALUE);
        check(all.isDone() && !all.isCompletedExceptionally() && waiter.isDone() && !waiter.isCompletedExceptionally(),
            "independent builds complete normally");
        var late = emptyBuild(generation);
        var lateWait = JeiOptStartupProgressState.publicationFuture(generation);
        check(!lateWait.isDone(), "later registration opens a fresh barrier");
        JeiOptStartupProgressState.trackPublication(generation, late);
        JeiOptClientTickQueue.clear();
        check(late.isCancelled() && lateWait.isCancelled(), "clearing unfinished work cancels the wait");
        JeiOptStartupProgressState.cancel(generation);

        JeiOptStartupProgressState.begin(generation);
        JeiOptStartupProgressState.registerBuild(generation, 2, 125);
        JeiOptStartupProgressState.markChunkCompleted(generation);
        JeiOptStartupProgressState.registerBuild(generation, 1, 10);
        JeiOptStartupProgressState.markReady(generation);
        var totals = JeiOptStartupProgressState.snapshot();
        check(totals.completedChunks() == 1 && totals.totalChunks() == 3 && totals.totalIngredients() == 135
            && totals.stage() == JeiOptStartupProgressState.Stage.INDEXING, "aggregate progress across filters");
        JeiOptStartupProgressState.cancel(generation);
    }

    private static CompletableFuture<?> emptyBuild(long generation) {
        return AsyncIngredientFilterBuilder.buildBudgetedAsync(List.of(),
            (AsyncIngredientFilterBuilder.HiddenStateUpdater) element -> {}, null, (search, info) -> {},
            500, generation, null);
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

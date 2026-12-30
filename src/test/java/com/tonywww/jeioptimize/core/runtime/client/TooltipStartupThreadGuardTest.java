package com.tonywww.jeioptimize.core.runtime.client;

import com.tonywww.jeioptimize.core.index.client.AsyncIngredientFilterBuilder;
import com.tonywww.jeioptimize.core.publication.client.JeiOptFilterBuildGate;
import com.tonywww.jeioptimize.core.publication.client.JeiOptRuntimePublication;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.JeiOptStartupProgressState;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.io.InputStream;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class TooltipStartupThreadGuardTest {
    public static void main(String[] arguments) throws Exception {
        verifyNoThreadLocalLookup();
        verifyIndependentBuilds();
        check(!JeiOptExecutors.isJeiStartThread(), "caller is not the startup thread");
        long generation = JeiOptRuntimeState.currentGeneration();
        try {
            verifySuccessAndFailure(generation);
            verifyCancellationAndReplacement(generation);
            verifyTickCancellation(generation);
            verifyContinuation(generation);
            verifyQueuedCancellation(generation);
            verifyWorkerShutdown(generation, false);
            verifyWorkerShutdown(generation, true);
            verifySuccessAndFailure(generation);
        } finally {
            JeiOptExecutors.cancelJeiStart();
        }
        check(!JeiOptExecutors.isJeiStartThread(), "caller remains outside startup after teardown");
        System.out.println("TooltipStartupThreadGuardTest passed");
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

    private static void verifyNoThreadLocalLookup() throws Exception {
        check(Modifier.isVolatile(JeiOptExecutors.class.getDeclaredField("activeJeiStartThread").getModifiers()),
            "startup thread identity is published across threads");
        ClassNode executors = new ClassNode();
        try (InputStream source = JeiOptExecutors.class.getResourceAsStream("JeiOptExecutors.class")) {
            new ClassReader(source).accept(executors, 0);
        }
        var guard = executors.methods.stream().filter(method -> method.name.equals("isJeiStartThread"))
            .findFirst().orElseThrow();
        for (var instruction : guard.instructions) {
            check(!(instruction instanceof MethodInsnNode call && call.owner.equals("java/lang/ThreadLocal")),
                "hot startup-thread guard must avoid ThreadLocal lookups");
        }
    }

    private static void verifySuccessAndFailure(long generation) throws Exception {
        JeiOptExecutors.runJeiStartAsync(generation, () -> {
            check(JeiOptExecutors.isJeiStartThread(), "running task owns the guard");
            check(JeiOptExecutors.currentJeiStartGeneration() == generation, "task context is retained");
            Future<?> worker = JeiOptExecutors.workerExecutor().submit(() ->
                check(!JeiOptExecutors.isJeiStartThread(), "other workers do not own the startup guard"));
            try {
                worker.get(10, TimeUnit.SECONDS);
            } catch (Exception failure) {
                throw new AssertionError("worker check failed", failure);
            }
        }).get(10, TimeUnit.SECONDS);
        assertRetired();
        IllegalStateException expected = new IllegalStateException("test startup failure");
        Future<?> failed = JeiOptExecutors.runJeiStartAsync(generation, () -> {
            check(JeiOptExecutors.isJeiStartThread(), "failing task owns the guard");
            throw expected;
        });
        try {
            failed.get(10, TimeUnit.SECONDS);
            throw new AssertionError("startup failure was swallowed");
        } catch (ExecutionException failure) {
            check(failure.getCause() == expected, "original startup failure is retained");
        }
        assertRetired();
        JeiOptExecutors.shutdownWorkerExecutor();
    }

    private static void verifyTickCancellation(long generation) throws Exception {
        Future<?> waiter = JeiOptExecutors.runJeiStartAsync(generation, () -> {
            try {
                JeiOptClientTickQueue.awaitNextClientTick();
                throw new AssertionError("cleared tick completed normally");
            } catch (Error cancelled) {
                if (!JeiOptExecutors.isJeiStartCancellation(cancelled)) {
                    throw cancelled;
                }
            }
        });
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (JeiOptClientTickQueue.size() == 0 && System.nanoTime() < deadline) {
            Thread.sleep(1);
        }
        check(JeiOptClientTickQueue.size() == 1, "startup reached the tick barrier");
        JeiOptClientTickQueue.clear();
        waiter.get(5, TimeUnit.SECONDS);

        var owner = new CompletableFuture<Void>();
        owner.whenComplete((v, failure) -> JeiOptClientTickQueue.enqueue(() -> {}));
        JeiOptClientTickQueue.enqueue(generation, owner, () -> {
            JeiOptClientTickQueue.clear();
            return false;
        });
        JeiOptClientTickQueue.drain(1, Long.MAX_VALUE);
        check(owner.isCancelled() && JeiOptClientTickQueue.size() == 1, "discard old retry, retain reentrant work");
        JeiOptClientTickQueue.drain(1, Long.MAX_VALUE);
        check(JeiOptClientTickQueue.size() == 0, "new work drains once");
        var finished = CompletableFuture.completedFuture(null);
        JeiOptClientTickQueue.enqueue(generation, finished, () -> { throw new AssertionError("finished barrier repeated"); });
        JeiOptClientTickQueue.enqueue(generation - 1, null, () -> { throw new AssertionError("stale compact ran"); });
        JeiOptClientTickQueue.drain(2, Long.MAX_VALUE);
        check(JeiOptClientTickQueue.size() == 0, "terminal work cannot be requeued");
    }

    private static void verifyContinuation(long generation) {
        long limit = System.nanoTime() + 1_000_000_000L;
        long now = limit - 10_000_000L;
        JeiOptClientTickQueue.enqueue(() -> check(JeiOptClientTickQueue.sliceDeadline(now) == now + 5_000_000L,
            "leave time for the next waiting task"));
        JeiOptClientTickQueue.enqueue(() -> check(JeiOptClientTickQueue.sliceDeadline(now) == limit,
            "last owner can use all remaining time"));
        JeiOptClientTickQueue.drain(2, limit);
        var calls = new StringBuilder();
        var owner = new CompletableFuture<Void>();
        JeiOptClientTickQueue.enqueue(() -> {
            JeiOptClientTickQueue.continueOrEnqueue(generation, owner, () -> {
                calls.append('a');
                return true;
            }, 0);
            calls.append('b');
        });
        JeiOptClientTickQueue.drain(1, Long.MAX_VALUE);
        check(calls.toString().equals("ab"), "continue immediately with a free tick budget");
        JeiOptClientTickQueue.enqueue(() -> JeiOptClientTickQueue.continueOrEnqueue(generation, owner, () -> {
            calls.append('d');
            JeiOptClientTickQueue.clear();
            return false;
        }, 0));
        JeiOptClientTickQueue.enqueue(() -> { calls.append('c'); });
        JeiOptClientTickQueue.drain(2, Long.MAX_VALUE);
        check(calls.toString().equals("abc"), "do not jump the queue");
        JeiOptClientTickQueue.drain(1, Long.MAX_VALUE);
        check(calls.toString().equals("abcd") && owner.isCancelled(), "stale retry cannot cross a clear");
    }

    private static void verifyCancellationAndReplacement(long generation) throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> exited = new CompletableFuture<>();
        Future<?> cancelled = JeiOptExecutors.runJeiStartAsync(generation, () -> {
            try {
                check(JeiOptExecutors.isJeiStartThread(), "cancelled task initially owns the guard");
                JeiOptRuntimePublication.deferCallbacks(generation, () -> { throw new AssertionError("stale callback"); });
                JeiOptRuntimePublication.deferInstallation(() -> { throw new AssertionError("stale runtime"); });
                entered.countDown();
                awaitIgnoringInterrupts(release);
                check(JeiOptExecutors.isJeiStartThread(), "cancelled task owns the guard until it exits");
                exited.complete(null);
            } catch (Throwable failure) {
                exited.completeExceptionally(failure);
                throw failure;
            }
        });
        try {
            await(entered);
            check(!JeiOptExecutors.isJeiStartThread(), "caller is excluded during startup");
            var stale = JeiOptExecutors.runJeiStartAsync(generation - 1, () -> {
                throw new AssertionError("stale startup entered the executor");
            });
            check(stale.isCancelled() && !cancelled.isDone(), "late submission cannot replace a newer startup");
            check(JeiOptExecutors.cancelJeiStart(), "running startup is cancelled");
            check(cancelled.isCancelled(), "future can finish before the cancelled task exits");
            Future<?> replacement = JeiOptExecutors.runJeiStartAsync(generation, () -> {
                check(exited.isDone(), "replacement waits for cancelled task to exit");
                check(JeiOptExecutors.isJeiStartThread(), "replacement reacquires the guard");
                var actions = JeiOptExecutors.startActions();
                check(actions.callbacks == null && actions.install == null, "startup tasks never share pending publication");
            });
            release.countDown();
            replacement.get(10, TimeUnit.SECONDS);
            exited.get(10, TimeUnit.SECONDS);
            assertRetired();
        } finally {
            release.countDown();
        }
    }

    private static void verifyWorkerShutdown(long generation, boolean resize) throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch waiting = new CountDownLatch(1);
        JeiOptExecutors.configureWorkerThreads(1);
        try {
            CompletableFuture<Void> running = JeiOptExecutors.runAsync(() -> {
                entered.countDown();
                awaitIgnoringInterrupts(release);
            });
            await(entered);
            CompletableFuture<Integer> queued = JeiOptExecutors.supplyAsync(() -> 42);
            Future<?> submitted = JeiOptExecutors.workerExecutor().submit(() -> {});
            CompletableFuture<Void> all = CompletableFuture.allOf(running, queued);
            Future<?> starter = JeiOptExecutors.runJeiStartAsync(generation, () -> {
                waiting.countDown();
                JeiOptExecutors.awaitJeiStartTask(all);
            });
            await(waiting);
            if (resize) {
                JeiOptExecutors.configureWorkerThreads(2);
            } else {
                JeiOptExecutors.cancelJeiStart();
                JeiOptExecutors.shutdownWorkerExecutor();
            }
            check(queued.isCancelled() && submitted.isCancelled(), "drained worker futures must terminate");
            release.countDown();
            running.get(10, TimeUnit.SECONDS);
            try {
                all.get(10, TimeUnit.SECONDS);
                throw new AssertionError("lost cancellation of queued work");
            } catch (ExecutionException expected) {
                check(expected.getCause() instanceof CancellationException, "queue cancellation reaches the barrier");
            }
            try {
                starter.get(10, TimeUnit.SECONDS);
                throw new AssertionError("cancelled warmup completed normally");
            } catch (CancellationException | ExecutionException expected) {
                check(starter.isDone(), "startup waiter retired");
            }
            JeiOptExecutors.runJeiStartAsync(generation, () -> {}).get(10, TimeUnit.SECONDS);
            check(JeiOptExecutors.supplyAsync(() -> 42).get(10, TimeUnit.SECONDS) == 42,
                "replacement worker pool accepts new work");
        } finally {
            release.countDown();
            JeiOptExecutors.shutdownWorkerExecutor();
            JeiOptExecutors.configureWorkerThreads(2);
        }
    }

    private static void verifyQueuedCancellation(long generation) throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> exited = new CompletableFuture<>();
        JeiOptExecutors.runJeiStartAsync(generation, () -> {
            try {
                entered.countDown();
                awaitIgnoringInterrupts(release);
                check(JeiOptExecutors.isJeiStartThread(), "queue cancellation preserves the active guard");
                try {
                    JeiOptExecutors.runAsync(() -> {});
                    throw new AssertionError("cancelled startup submitted work after worker shutdown");
                } catch (Error cancelled) {
                    if (!JeiOptExecutors.isJeiStartCancellation(cancelled)) {
                        throw cancelled;
                    }
                }
                exited.complete(null);
            } catch (Throwable failure) {
                exited.completeExceptionally(failure);
                throw failure;
            }
        });
        try {
            await(entered);
            Future<?> queued = JeiOptExecutors.runJeiStartAsync(generation, () -> {
                throw new AssertionError("cancelled queued startup ran");
            });
            check(JeiOptExecutors.cancelJeiStart(), "queued startup is cancelled");
            JeiOptExecutors.shutdownWorkerExecutor();
            release.countDown();
            exited.get(10, TimeUnit.SECONDS);
            try {
                queued.get(10, TimeUnit.SECONDS);
                throw new AssertionError("queued cancellation was lost");
            } catch (CancellationException expected) {
                check(queued.isCancelled(), "queued task stays cancelled");
            }
            assertRetired();
        } finally {
            release.countDown();
        }
    }

    private static void assertRetired() throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (JeiOptExecutors.hasJeiStartExecutor() && System.nanoTime() < deadline) {
            Thread.sleep(1);
        }
        check(!JeiOptExecutors.hasJeiStartExecutor(), "startup executor is retired");
        var owner = JeiOptExecutors.class.getDeclaredField("activeJeiStartThread");
        owner.setAccessible(true);
        check(owner.get(null) == null, "teardown releases the startup thread reference");
    }

    private static void await(CountDownLatch latch) throws InterruptedException {
        check(latch.await(10, TimeUnit.SECONDS), "startup synchronization timed out");
    }

    private static void awaitIgnoringInterrupts(CountDownLatch latch) {
        boolean interrupted = false;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        try {
            while (latch.getCount() != 0) {
                try {
                    check(latch.await(Math.max(1, deadline - System.nanoTime()), TimeUnit.NANOSECONDS),
                        "cancelled startup synchronization timed out");
                } catch (InterruptedException expected) {
                    interrupted = true;
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

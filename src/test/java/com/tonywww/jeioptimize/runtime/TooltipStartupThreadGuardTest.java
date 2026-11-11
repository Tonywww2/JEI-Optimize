package com.tonywww.jeioptimize.runtime;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.io.InputStream;
import java.lang.reflect.Modifier;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

public final class TooltipStartupThreadGuardTest {
    public static void main(String[] arguments) throws Exception {
        verifyNoThreadLocalLookup();
        check(!JeiOptExecutors.isJeiStartThread(), "caller is not the startup thread");
        long generation = JeiOptRuntimeState.currentGeneration();
        try {
            verifySuccessAndFailure(generation);
            verifyCancellationAndReplacement(generation);
            verifyQueuedCancellation(generation);
            verifySuccessAndFailure(generation);
        } finally {
            JeiOptExecutors.cancelJeiStart();
        }
        check(!JeiOptExecutors.isJeiStartThread(), "caller remains outside startup after teardown");
        System.out.println("TooltipStartupThreadGuardTest passed");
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

    private static void verifyCancellationAndReplacement(long generation) throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> exited = new CompletableFuture<>();
        Future<?> cancelled = JeiOptExecutors.runJeiStartAsync(generation, () -> {
            try {
                check(JeiOptExecutors.isJeiStartThread(), "cancelled task initially owns the guard");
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
            check(JeiOptExecutors.cancelJeiStart(), "running startup is cancelled");
            check(cancelled.isCancelled(), "future can finish before the cancelled task exits");
            Future<?> replacement = JeiOptExecutors.runJeiStartAsync(generation, () -> {
                check(exited.isDone(), "replacement waits for cancelled task to exit");
                check(JeiOptExecutors.isJeiStartThread(), "replacement reacquires the guard");
            });
            release.countDown();
            replacement.get(10, TimeUnit.SECONDS);
            exited.get(10, TimeUnit.SECONDS);
            assertRetired();
        } finally {
            release.countDown();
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

package com.tonywww.jeioptimize.core.runtime.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.platform.runtime.client.ClientContext;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class JeiOptExecutors {
    private static final Logger LOGGER = LoggerFactory.getLogger(JeiOptExecutors.class);

    private static final int DEFAULT_WORKER_THREADS = 2;
    private static final int MIN_WORKER_THREADS = 1;
    private static final int MAX_WORKER_THREADS = 8;

    private static final Executor MAIN_THREAD = command -> {
        Objects.requireNonNull(command, "command");
        if (ClientContext.isSameThread()) {
            command.run();
        } else {
            ClientContext.execute(command);
        }
    };

    private static final Object LOCK = new Object();
    private static ExecutorService workerExecutor;
    private static int workerThreadCount = DEFAULT_WORKER_THREADS;

    private static final Object JEI_START_LOCK = new Object();
    private static final ThreadLocal<JeiStartTask> CURRENT_JEI_START = new ThreadLocal<>();
    private static volatile Thread activeJeiStartThread;
    private static ExecutorService jeiStartExecutor;
    private static JeiStartTask latestJeiStart;

    private JeiOptExecutors() {
    }

    public static Executor mainThreadExecutor() {
        return MAIN_THREAD;
    }

    public static void executeOnMainThread(Runnable command) {
        MAIN_THREAD.execute(command);
    }

    public static Future<?> runJeiStartAsync(long generation, Runnable runnable) {
        Objects.requireNonNull(runnable, "runnable");
        synchronized (JEI_START_LOCK) {
            // Completion callbacks can reenter startup before the original caller submits its task.
            if (!JeiOptRuntimeState.isCurrent(generation)) {
                CompletableFuture<Void> stale = new CompletableFuture<>();
                stale.cancel(false);
                return stale;
            }
            JeiStartTask task = new JeiStartTask(generation);
            if (latestJeiStart != null) {
                latestJeiStart.cancel();
            }
            ExecutorService executor = jeiStartExecutorLocked();
            FutureTask<Void> future = new FutureTask<>(() -> {
                CURRENT_JEI_START.set(task);
                activeJeiStartThread = Thread.currentThread();
                try {
                    checkJeiStartActive();
                    runnable.run();
                    checkJeiStartActive();
                } finally {
                    task.actions.clear();
                    CURRENT_JEI_START.remove();
                    activeJeiStartThread = null;
                    retireJeiStartExecutor(task, executor);
                }
                return null;
            });
            task.attach(future);
            latestJeiStart = task;
            executor.execute(future);
            return future;
        }
    }

    public static boolean cancelJeiStart() {
        synchronized (JEI_START_LOCK) {
            if (latestJeiStart == null) {
                return false;
            }
            JeiStartTask cancelledTask = latestJeiStart;
            cancelledTask.cancel();
            ExecutorService executor = jeiStartExecutor;
            if (executor == null || executor.isShutdown()) {
                latestJeiStart = null;
            } else {
                executor.execute(() -> retireJeiStartExecutor(cancelledTask, executor));
            }
            return true;
        }
    }

    public static boolean isJeiStartRunning() {
        synchronized (JEI_START_LOCK) {
            return latestJeiStart != null;
        }
    }

    public static boolean isJeiStartThread() {
        // Startup tasks are serialized, including cancelled tasks that have not exited yet.
        return Thread.currentThread() == activeJeiStartThread;
    }

    public static long currentJeiStartGeneration() {
        return isJeiStartThread() ? CURRENT_JEI_START.get().generation : JeiOptRuntimeState.currentGeneration();
    }

    // Confined to the startup task. Only the publication coordinator supplies or consumes these actions.
    static StartActions startActions() {
        JeiStartTask task = CURRENT_JEI_START.get();
        if (task == null) {
            throw new IllegalStateException("Only the JEI startup thread owns startup actions");
        }
        ensureJeiStartActive(task);
        return task.actions;
    }

    static final class StartActions {
        Runnable callbacks;
        Runnable install;

        void clear() {
            callbacks = null;
            install = null;
        }
    }

    public static void deferStartCallbacks(long generation, Runnable callbacks) {
        StartActions actions = startActions();
        checkJeiStartGeneration(generation);
        if (actions.callbacks != null) {
            throw new IllegalStateException("JEI runtime callbacks are already pending publication");
        }
        actions.callbacks = Objects.requireNonNull(callbacks, "callbacks");
    }

    public static void deferStartInstallation(Runnable install) {
        StartActions actions = startActions();
        if (actions.callbacks == null || actions.install != null) {
            throw new IllegalStateException("Unexpected JEI runtime installation order");
        }
        actions.install = Objects.requireNonNull(install, "install");
    }

    public static Runnable pendingInstallation() {
        return startActions().install;
    }

    public static Runnable takeStartCallbacks() {
        StartActions actions = startActions();
        Runnable callbacks = actions.callbacks;
        actions.clear();
        return callbacks;
    }

    public static void clearStartActions() {
        startActions().clear();
    }

    public static void checkJeiStartActive() {
        if (isJeiStartThread()) {
            ensureJeiStartActive(CURRENT_JEI_START.get());
        }
    }

    public static void checkJeiStartGeneration(long generation) {
        if (!JeiOptRuntimeState.isCurrent(generation)) {
            throw new JeiStartCancelled();
        }
    }

    public static boolean isJeiStartCancellation(Throwable throwable) {
        return throwable instanceof JeiStartCancelled;
    }

    public static void awaitJeiStartTask(CompletableFuture<?> future) {
        Objects.requireNonNull(future, "future");
        JeiStartTask task = CURRENT_JEI_START.get();
        if (task == null) {
            throw new IllegalStateException("Only the JEI startup thread may wait for startup work");
        }
        ensureJeiStartActive(task);
        try {
            future.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new JeiStartCancelled();
        } catch (CancellationException e) {
            throw new JeiStartCancelled();
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof CancellationException) {
                throw new JeiStartCancelled();
            }
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new RuntimeException(cause != null ? cause : e);
        }
        ensureJeiStartActive(task);
    }

    public static void runOnMainThreadAndWait(Runnable command) {
        Objects.requireNonNull(command, "command");
        JeiStartTask task = CURRENT_JEI_START.get();
        if (task != null) {
            ensureJeiStartActive(task);
        }

        if (ClientContext.isSameThread()) {
            if (task != null) {
                ensureJeiStartActive(task);
            }
            command.run();
            return;
        }

        FutureTask<Void> publication = new FutureTask<>(() -> {
            if (task != null) {
                ensureJeiStartActive(task);
            }
            command.run();
            return null;
        });
        ClientContext.execute(publication);
        try {
            publication.get();
        } catch (InterruptedException e) {
            publication.cancel(false);
            Thread.currentThread().interrupt();
            throw new JeiStartCancelled();
        } catch (CancellationException e) {
            throw new JeiStartCancelled();
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (task != null && cause instanceof CancellationException) {
                throw new JeiStartCancelled();
            }
            if (cause instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (cause instanceof Error error) {
                throw error;
            }
            throw new RuntimeException(cause != null ? cause : e);
        }
        if (task != null) {
            ensureJeiStartActive(task);
        }
    }

    public static ExecutorService workerExecutor() {
        synchronized (LOCK) {
            return workerExecutorLocked();
        }
    }

    private static ExecutorService workerExecutorLocked() {
        // Stop may have cancelled the caller after its last chunk check. A retired
        // startup must not recreate the worker pool after shutdown.
        checkJeiStartActive();
        if (workerExecutor == null || workerExecutor.isShutdown()) {
            workerExecutor = Executors.newFixedThreadPool(workerThreadCount, newWorkerThreadFactory());
        }
        return workerExecutor;
    }

    public static void configureWorkerThreads(int requestedThreadCount) {
        int boundedThreadCount = clamp(requestedThreadCount, MIN_WORKER_THREADS, MAX_WORKER_THREADS);
        ExecutorService previous;
        synchronized (LOCK) {
            if (workerThreadCount == boundedThreadCount) {
                return;
            }
            workerThreadCount = boundedThreadCount;
            previous = workerExecutor;
            workerExecutor = null;
        }
        stopWorkers(previous);
    }

    public static <T> CompletableFuture<T> supplyAsync(Supplier<T> supplier) {
        Objects.requireNonNull(supplier, "supplier");
        CompletableFuture<T> result = new CompletableFuture<>();
        synchronized (LOCK) {
            workerExecutorLocked().execute(new WorkerTask<>(supplier, result));
        }
        return result;
    }

    public static CompletableFuture<Void> runAsync(Runnable runnable) {
        Objects.requireNonNull(runnable, "runnable");
        return supplyAsync(() -> {
            runnable.run();
            return null;
        });
    }

    public static void shutdownWorkerExecutor() {
        ExecutorService previous;
        synchronized (LOCK) {
            previous = workerExecutor;
            workerExecutor = null;
        }
        stopWorkers(previous);
    }

    private static void stopWorkers(ExecutorService executor) {
        if (executor == null) {
            return;
        }
        // shutdownNow removes queued work without completing its futures. Completion callbacks
        // may run inline and submit more work, so retire the pool and release LOCK first.
        List<Runnable> abandoned = executor.shutdownNow();
        for (Runnable task : abandoned) {
            if (task instanceof WorkerTask<?> worker) {
                worker.result().cancel(false);
            } else if (task instanceof Future<?> future) {
                future.cancel(false);
            }
        }
    }

    private record WorkerTask<T>(Supplier<T> action, CompletableFuture<T> result) implements Runnable {
        @Override
        public void run() {
            if (result.isDone()) {
                return;
            }
            try {
                result.complete(action.get());
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        }
    }

    private static ExecutorService jeiStartExecutorLocked() {
        if (jeiStartExecutor == null || jeiStartExecutor.isShutdown()) {
            jeiStartExecutor = Executors.newSingleThreadExecutor(runnable -> {
                Thread thread = new Thread(runnable, ModInfo.MOD_ID + "-start");
                thread.setDaemon(true);
                thread.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
                thread.setUncaughtExceptionHandler((t, e) ->
                    LOGGER.error("Uncaught exception on {}", t.getName(), e));
                return thread;
            });
        }
        return jeiStartExecutor;
    }

    private static void retireJeiStartExecutor(JeiStartTask task, ExecutorService executor) {
        synchronized (JEI_START_LOCK) {
            if (latestJeiStart != task) {
                return;
            }
            latestJeiStart = null;
            if (jeiStartExecutor == executor) {
                jeiStartExecutor = null;
                executor.shutdown();
            }
        }
    }

    static boolean hasJeiStartExecutor() {
        synchronized (JEI_START_LOCK) {
            return jeiStartExecutor != null;
        }
    }

    private static void ensureJeiStartActive(JeiStartTask task) {
        if (task.cancelled.get()
            || !JeiOptRuntimeState.isCurrent(task.generation)
            || (CURRENT_JEI_START.get() == task && Thread.currentThread().isInterrupted())) {
            throw new JeiStartCancelled();
        }
    }

    private static ThreadFactory newWorkerThreadFactory() {
        AtomicInteger threadIndex = new AtomicInteger(1);
        ClassLoader contextClassLoader = Thread.currentThread().getContextClassLoader();
        return runnable -> {
            Thread thread = new Thread(runnable, ModInfo.MOD_ID + "-worker-" + threadIndex.getAndIncrement());
            thread.setDaemon(true);
            thread.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
            if (contextClassLoader != null) {
                thread.setContextClassLoader(contextClassLoader);
            }
            thread.setUncaughtExceptionHandler((t, e) ->
                LOGGER.error("Uncaught exception in {}", t.getName(), e)
            );
            return thread;
        };
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static final class JeiStartTask {
        private final long generation;
        private final AtomicBoolean cancelled = new AtomicBoolean();
        private final StartActions actions = new StartActions();
        private FutureTask<Void> future;

        private JeiStartTask(long generation) {
            this.generation = generation;
        }

        private void attach(FutureTask<Void> future) {
            this.future = future;
        }

        private void cancel() {
            cancelled.set(true);
            if (future != null) {
                future.cancel(true);
            }
        }
    }

    private static final class JeiStartCancelled extends Error {
        private JeiStartCancelled() {
            super("JEI startup was cancelled", null, false, false);
        }
    }
}

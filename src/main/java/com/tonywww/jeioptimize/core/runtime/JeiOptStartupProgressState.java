package com.tonywww.jeioptimize.core.runtime;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

public final class JeiOptStartupProgressState {
    private static final Object LOCK = new Object();
    private static final CompletableFuture<Void> ALREADY_PUBLISHED = CompletableFuture.completedFuture(null);

    private static long generation = Long.MIN_VALUE;
    private static Stage stage = Stage.HIDDEN;
    private static volatile Snapshot inactive = new Snapshot(Stage.HIDDEN, 0, 0, 0);
    private static int completedChunks;
    private static int totalChunks;
    private static int totalIngredients;
    private static boolean buildRegistered;
    private static int preparingBuilds;
    private static int pendingInstallations;
    private static double callbackProgress;
    private static boolean runtimeComplete;
    private static CompletableFuture<Void> publication = ALREADY_PUBLISHED;

    private JeiOptStartupProgressState() {
    }

    public static void begin(long newGeneration) {
        CompletableFuture<Void> previous;
        synchronized (LOCK) {
            previous = publication;
            generation = newGeneration;
            inactive = null;
            stage = Stage.PREPARING;
            completedChunks = 0;
            totalChunks = 0;
            totalIngredients = 0;
            buildRegistered = false;
            preparingBuilds = 0;
            pendingInstallations = 0;
            callbackProgress = 0;
            runtimeComplete = false;
            publication = new CompletableFuture<>();
        }
        if (!previous.isDone()) {
            previous.cancel(false);
        }
    }

    public static boolean registerBuild(long expectedGeneration, int chunks, int ingredients) {
        synchronized (LOCK) {
            if (generation != expectedGeneration || stage == Stage.CANCELLED || stage == Stage.HIDDEN) {
                return false;
            }
            if (stage == Stage.PUBLISHED) {
                // A later plugin can register another filter after the previous batch installed.
                publication = new CompletableFuture<>();
            }
            buildRegistered = true;
            preparingBuilds++;
            pendingInstallations++;
            totalChunks += Math.max(0, chunks);
            totalIngredients += Math.max(0, ingredients);
            stage = totalChunks == completedChunks ? Stage.READY : Stage.INDEXING;
            return true;
        }
    }

    public static void markChunkCompleted(long expectedGeneration) {
        synchronized (LOCK) {
            if (generation != expectedGeneration || !buildRegistered || stage != Stage.INDEXING) {
                return;
            }
            completedChunks = Math.min(totalChunks, completedChunks + 1);
        }
    }

    public static void markReady(long expectedGeneration) {
        synchronized (LOCK) {
            if (generation != expectedGeneration || !buildRegistered
                || (stage != Stage.INDEXING && stage != Stage.READY)) {
                return;
            }
            if (preparingBuilds > 0 && --preparingBuilds == 0) {
                completedChunks = totalChunks;
                stage = Stage.READY;
            }
        }
    }

    public static CompletableFuture<Void> publicationFuture(long expectedGeneration) {
        synchronized (LOCK) {
            if (generation != expectedGeneration || !buildRegistered) {
                return ALREADY_PUBLISHED;
            }
            return publication;
        }
    }

    /** Releases runtime publication waiters even if building, sealing, or installing the filter fails. */
    public static void trackPublication(long expectedGeneration, CompletableFuture<?> filterPublication) {
        filterPublication.whenComplete((ignored, failure) -> {
            if (failure == null) {
                markPublished(expectedGeneration);
            } else {
                Throwable cause = failure;
                while (cause instanceof CompletionException && cause.getCause() != null) {
                    cause = cause.getCause();
                }
                fail(expectedGeneration, cause);
            }
        });
    }

    public static void markPublished(long expectedGeneration) {
        CompletableFuture<Void> toComplete;
        synchronized (LOCK) {
            if (generation != expectedGeneration || !buildRegistered
                || stage == Stage.CANCELLED || stage == Stage.HIDDEN) {
                return;
            }
            if (pendingInstallations == 0 || --pendingInstallations > 0) {
                return;
            }
            preparingBuilds = 0;
            completedChunks = totalChunks;
            if (runtimeComplete) {
                hide();
            } else {
                stage = Stage.PUBLISHED;
            }
            toComplete = publication;
        }
        toComplete.complete(null);
    }

    public static void runtimeCallbacks(long expectedGeneration, int completed, int count) {
        synchronized (LOCK) {
            if (generation == expectedGeneration && inactive == null && pendingInstallations == 0) {
                stage = Stage.PUBLISHED;
                callbackProgress = count == 0 ? 1.0 : (double) completed / count;
            }
        }
    }

    public static void markRuntimeComplete(long expectedGeneration) {
        CompletableFuture<Void> toComplete = null;
        synchronized (LOCK) {
            if (generation != expectedGeneration || stage == Stage.CANCELLED || stage == Stage.HIDDEN) {
                return;
            }
            runtimeComplete = true;
            if (!buildRegistered) {
                hide();
                toComplete = publication;
            } else if (stage == Stage.PUBLISHED) {
                hide();
            }
        }
        if (toComplete != null) {
            toComplete.complete(null);
        }
    }

    public static void fail(long expectedGeneration, Throwable error) {
        CompletableFuture<Void> toFail;
        synchronized (LOCK) {
            if (generation != expectedGeneration || stage == Stage.CANCELLED || stage == Stage.HIDDEN) {
                return;
            }
            hide();
            toFail = publication;
        }
        toFail.completeExceptionally(error);
    }

    public static void cancel(long expectedGeneration) {
        CompletableFuture<Void> toCancel;
        synchronized (LOCK) {
            if (generation != expectedGeneration) {
                return;
            }
            stage = Stage.CANCELLED;
            completedChunks = 0;
            totalChunks = 0;
            totalIngredients = 0;
            buildRegistered = false;
            preparingBuilds = 0;
            pendingInstallations = 0;
            callbackProgress = 0;
            runtimeComplete = false;
            inactive = new Snapshot(stage, 0, 0, 0);
            toCancel = publication;
        }
        if (!toCancel.isDone()) {
            toCancel.cancel(false);
        }
    }

    private static void hide() {
        stage = Stage.HIDDEN;
        inactive = new Snapshot(stage, completedChunks, totalChunks, totalIngredients);
    }

    public static Snapshot snapshot() {
        Snapshot cached = inactive;
        if (cached != null) {
            return cached;
        }
        synchronized (LOCK) {
            return new Snapshot(stage, completedChunks, totalChunks, totalIngredients, callbackProgress);
        }
    }

    public static boolean blocksJeiInput() {
        return inactive == null;
    }

    public static boolean blocksJeiRendering(boolean runtimeAvailable) {
        return !runtimeAvailable || blocksJeiInput();
    }

    public enum Stage {
        HIDDEN,
        PREPARING,
        INDEXING,
        READY,
        PUBLISHED,
        CANCELLED
    }

    public record Snapshot(Stage stage, int completedChunks, int totalChunks, int totalIngredients, double callbackProgress) {
        public Snapshot(Stage stage, int completedChunks, int totalChunks, int totalIngredients) {
            this(stage, completedChunks, totalChunks, totalIngredients, 0);
        }

        public double displayFraction() {
            return stage == Stage.PUBLISHED ? 0.90 + 0.09 * callbackProgress : 0.90 * fraction();
        }

        public boolean visible() {
            return stage != Stage.HIDDEN && stage != Stage.CANCELLED;
        }

        public double fraction() {
            if (totalChunks <= 0) {
                return stage == Stage.READY || stage == Stage.PUBLISHED ? 1.0D : 0.0D;
            }
            return Math.min(1.0D, Math.max(0.0D, (double) completedChunks / totalChunks));
        }
    }
}

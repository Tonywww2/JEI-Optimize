package com.tonywww.jeioptimize.platform.index.client;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * One client producer and one detached writer for an entire direct search. The outer JEI
 * deletion wrapper and JEC statistics still see every call on the client. Only the trie
 * insertion is recorded here. A value is an opaque reference, never compared or dereferenced.
 */
public final class JecTreeWriter {
    public static final class Route {
        volatile JecTreeWriter owner;
        Object selected;
        Object staging;
        JecTreeWriter.Insert put;

        Route(JecTreeWriter owner, Object original, Object staging, JecTreeWriter.Insert put) {
            this.selected = original;
            this.staging = staging;
            this.put = put;
            this.owner = owner;
        }

        /** A null return means this occurrence was already captured or replayed. */
        public Object write(String key, Object value) {
            JecTreeWriter writer = owner;
            return writer == null ? selected : writer.write(this, key, value);
        }

        public Object read() {
            JecTreeWriter writer = owner;
            return writer == null ? selected : writer.read(this);
        }
    }

    private static final int BATCH = 128;
    private static final int YIELD_PENDING = 8_192;
    // JEI emits several keys per element. Reserve headroom to finish the last admitted element.
    private static final int MAX_PENDING = YIELD_PENDING + 512;
    private static final int MAX_ROWS = 655_360;
    private static final int MAX_CHARS = 16 * 1024 * 1024;

    @FunctionalInterface
    interface Insert {
        void put(Object tree, String text, Object value);
    }

    private record Row(Route route, Object staging, Insert put, String key, Object value) {}

    private final Thread producer = Thread.currentThread();
    private final Function<Runnable, CompletableFuture<Void>> submit;
    private final BooleanSupplier valid;
    private final List<Route> routes = new ArrayList<>();
    private final List<Row> log = new ArrayList<>();
    private CompletableFuture<Void> writing;
    private int submitted;
    private int completed;
    private int characters;
    private int batches;
    private long submittedAt;
    private boolean collecting;
    private volatile boolean stopped;
    private String outcome;

    JecTreeWriter(Function<Runnable, CompletableFuture<Void>> submit, BooleanSupplier valid) {
        this.submit = submit;
        this.valid = valid;
    }

    Route attach(Object original, Object staging, Insert put) {
        var route = new Route(this, original, staging, put);
        routes.add(route);
        return route;
    }

    synchronized void begin() {
        if (outcome == null && !stopped) {
            if (producer != Thread.currentThread() || !valid.getAsBoolean() || collecting) {
                revert("invalidated");
            } else {
                collecting = true;
            }
        }
    }

    synchronized void end() {
        collecting = false;
        if (outcome == null && !stopped) pump();
    }

    synchronized Object write(Route route, String key, Object value) {
        if (outcome == null) {
            if (collecting && Thread.currentThread() == producer && !stopped && key != null
                && log.size() < MAX_ROWS && key.length() <= MAX_CHARS - characters
                && log.size() - completed < MAX_PENDING) {
                log.add(new Row(route, route.staging, route.put, key, value));
                characters += key.length();
                if (log.size() - submitted >= BATCH && (writing == null || writing.isDone())) pump();
                // Even if scheduling failed, revert already replayed this exact occurrence.
                return null;
            }
            revert("uncaptured-write");
        }
        return route.selected;
    }

    synchronized Object read(Route route) {
        if (outcome == null) revert("early-read");
        return route.selected;
    }

    synchronized boolean canCapture() {
        if (outcome != null || stopped) return true;
        // At the total journal limit hand off a complete prefix, then let JEC append the
        // remainder synchronously to the selected tree. No full replay merely due to size.
        if (log.size() >= MAX_ROWS - 512 || characters >= MAX_CHARS - 1_048_576) return finish();
        if (log.size() - completed >= YIELD_PENDING) pump();
        return outcome != null || log.size() - completed < YIELD_PENDING;
    }

    synchronized boolean finish() {
        if (outcome != null) return true;
        pump();
        if (outcome != null) return true;
        if (completed != log.size()) return false;
        retire(true, "published");
        return true;
    }

    // Cancellation may be delivered on a non-client thread. Never touch either live tree
    // here. A subsequent access to a retained instance replays before that access.
    synchronized void cancel() {
        stopped = true;
    }

    private void pump() {
        if (stopped || !valid.getAsBoolean()) {
            revert("invalidated");
            return;
        }
        if (writing != null) {
            if (!writing.isDone()) {
                if (System.nanoTime() - submittedAt > 500_000_000L) revert("writer-stalled");
                return;
            }
            if (writing.isCompletedExceptionally()) {
                revert("writer-failed");
                return;
            }
            completed = submitted;
            writing = null;
        }
        if (completed == log.size()) return;
        // The worker never sees the growing journal or live storage. No second writer can
        // start until the preceding future has published its completion.
        Row[] batch = log.subList(submitted, log.size()).toArray(Row[]::new);
        submitted = log.size();
        submittedAt = System.nanoTime();
        batches++;
        try {
            writing = submit.apply(() -> {
                for (Row row : batch) {
                    if (stopped) return;
                    if (Thread.currentThread().isInterrupted()) throw new java.util.concurrent.CancellationException();
                    row.put.put(row.staging, row.key, row.value);
                }
            });
        } catch (RuntimeException | LinkageError unavailable) {
            revert("writer-unavailable");
        }
    }

    private void revert(String reason) {
        stopped = true;
        // Includes the in-flight batch. Its private tree will never be selected after this.
        // Replay only JEC's pure insertion, never the deletion wrapper or a plugin callback.
        try {
            for (var row : log) row.put.put(row.route.selected, row.key, row.value);
        } finally {
            // A native insertion exception must reach JEI's full-build fallback exactly once.
            retire(false, reason);
        }
    }

    private void retire(boolean success, String reason) {
        outcome = reason;
        stopped = true;
        for (var route : routes) {
            if (success) route.selected = route.staging;
            route.staging = null;
            route.put = null;
            route.owner = null;
        }
        routes.clear();
        log.clear();
        writing = null;
    }

    synchronized String summary() {
        return "result=" + outcome + " submitted=" + submitted + " completed=" + completed
            + " batches=" + batches + " chars=" + characters;
    }
}

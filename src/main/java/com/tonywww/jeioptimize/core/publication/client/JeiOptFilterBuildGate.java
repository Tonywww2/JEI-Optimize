package com.tonywww.jeioptimize.core.publication.client;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public final class JeiOptFilterBuildGate {
    private long generation = Long.MIN_VALUE;
    private final List<CompletableFuture<?>> builds = new ArrayList<>();
    // Only the plugin that registered work needs a wait. Final publication still checks every failure.
    private volatile boolean newBuilds;

    public void begin(long generation) {
        List<CompletableFuture<?>> pending;
        synchronized (this) {
            pending = List.copyOf(builds);
            builds.clear();
            newBuilds = false;
            this.generation = generation;
        }
        // Cancellation runs completion callbacks inline. Keep them out of the gate lock.
        pending.forEach(build -> build.cancel(false));
    }

    public boolean register(long generation, CompletableFuture<?> build) {
        synchronized (this) {
            if (this.generation == generation) {
                builds.add(build);
                newBuilds = true;
                return true;
            }
        }
        build.cancel(false);
        return false;
    }

    public boolean hasNewBuilds() {
        return newBuilds;
    }

    public synchronized CompletableFuture<Void> completion(long generation) {
        if (this.generation != generation) {
            CompletableFuture<Void> cancelled = new CompletableFuture<>();
            cancelled.cancel(false);
            return cancelled;
        }
        newBuilds = false;
        CompletableFuture<Void> completion = CompletableFuture.allOf(builds.toArray(CompletableFuture[]::new));
        builds.removeIf(build -> build.isDone() && !build.isCompletedExceptionally());
        return completion;
    }

    public void clear() {
        begin(Long.MIN_VALUE);
    }
}

package com.tonywww.jeioptimize.core.publication.client;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

public final class JeiOptUiRefreshBatch {
    private static final ThreadLocal<JeiOptUiRefreshBatch> CURRENT = new ThreadLocal<>();
    private final IdentityHashMap<Object, Boolean> owners = new IdentityHashMap<>();
    private final List<Runnable> pending = new ArrayList<>();

    JeiOptUiRefreshBatch() {}

    public static boolean defer(Object owner, Runnable refresh) {
        JeiOptUiRefreshBatch batch = CURRENT.get();
        if (batch == null) {
            return false;
        }
        if (batch.owners.put(owner, Boolean.TRUE) == null) {
            batch.pending.add(refresh);
        }
        return true;
    }

    public static int runAndPublish(Runnable callbacks, Runnable publication, BooleanSupplier currentGeneration) {
        return run(() -> {
            if (!currentGeneration.getAsBoolean()) {
                throw new CancellationException("Stale JEI runtime callbacks");
            }
            callbacks.run();
            if (!currentGeneration.getAsBoolean()) {
                throw new CancellationException("Stale JEI runtime publication");
            }
            publication.run();
        }, currentGeneration);
    }

    public static int run(Runnable action, BooleanSupplier currentGeneration) {
        if (CURRENT.get() != null) {
            action.run();
            return 0;
        }
        JeiOptUiRefreshBatch batch = new JeiOptUiRefreshBatch();
        batch.within(action);
        return batch.flush(currentGeneration);
    }

    /** A single owner map survives all slices. Never intercept unrelated UI events between slices. */
    void within(Runnable action) {
        if (CURRENT.get() != null) {
            throw new IllegalStateException("Another startup batch is active");
        }
        CURRENT.set(this);
        try {
            action.run();
        } catch (RuntimeException | Error failure) {
            pending.clear();
            owners.clear();
            throw failure;
        } finally {
            CURRENT.remove();
        }
    }

    int flush(BooleanSupplier currentGeneration) {
        int count = pending.size();
        try {
            for (Runnable refresh : pending) {
                if (!currentGeneration.getAsBoolean()) {
                    throw new CancellationException("Stale JEI layout batch");
                }
                refresh.run();
            }
            return count;
        } finally {
            owners.clear();
            pending.clear();
        }
    }
}
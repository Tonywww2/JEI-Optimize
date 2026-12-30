package com.tonywww.jeioptimize.core.index.client;

import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;

import java.nio.file.Path;

/** One client extraction batch. Never retain a stack, a component or a configuration value. */
public final class IndexBatchContext implements AutoCloseable {
    private static final ThreadLocal<IndexBatchContext> ACTIVE = new ThreadLocal<>();
    private final IndexBatchContext previous;
    private final StartupProfile.Phase phase;
    private final Path[] inputs = new Path[4];
    private final Path[] results = new Path[4];
    private int cursor;
    private int hits;
    private int misses;

    private String schemaType;
    private String schemaMod;
    private String description;
    private int descriptionHits;
    private int descriptionMisses;
    private int componentChecks;

    IndexBatchContext(StartupProfile.Phase phase) {
        this.phase = phase;
        previous = ACTIVE.get();
        ACTIVE.set(this);
    }

    public static IndexBatchContext current() {
        return ACTIVE.get();
    }

    public static IndexBatchContext current(Path path) {
        // A mod-supplied file system can implement normalization with arbitrary side effects.
        return path.getClass().getModule() == Path.class.getModule() && path.isAbsolute() ? ACTIVE.get() : null;
    }

    public Path lookup(Path path) {
        for (int i = 0; i < inputs.length; i++) {
            Path input = inputs[i];
            if (input == null) {
                break;
            }
            // Windows equality alone is case-insensitive. Preserve the original spelling.
            if (input == path || input.equals(path) && input.toString().equals(path.toString())) {
                hits++;
                return input == results[i] ? path : results[i];
            }
        }
        return null;
    }

    public void remember(Path path, Path normalized) {
        misses++;
        inputs[cursor] = path;
        results[cursor] = normalized;
        cursor = (cursor + 1) % inputs.length;
    }

    public String description(String type, String mod) {
        if (type.equals(schemaType) && mod.equals(schemaMod)) {
            descriptionHits++;
            return description;
        }
        return null;
    }

    public void rememberDescription(String type, String mod, String formatted) {
        descriptionMisses++;
        schemaType = type;
        schemaMod = mod;
        description = formatted;
    }

    public void recordComponentCheck() {
        if (phase != null) {
            componentChecks++;
        }
    }

    @Override
    public void close() {
        if (previous == null) {
            ACTIVE.remove();
        } else {
            ACTIVE.set(previous);
        }
        if (phase != null && hits + misses + descriptionMisses + componentChecks != 0) {
            phase.detail = "pathHits=" + hits + " pathMisses=" + misses
                + " descriptionHits=" + descriptionHits + " descriptionMisses=" + descriptionMisses
                + " componentChecks=" + componentChecks;
        }
    }
}

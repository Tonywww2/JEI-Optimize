package com.tonywww.jeioptimize.platform.index.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.index.SearchFragmentFile;
import com.tonywww.jeioptimize.core.index.SearchFragments;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.runtime.client.ClientContext;
//? if forge {
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;
//?} else {
/*import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;
*///?}

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;

/** Prefetch during registration. Neither extraction nor publication waits for file I/O. */
public final class SearchOrderCache {
    private static final boolean ENABLED = Boolean.getBoolean("jet.persistSearchFragments");
    private final long generation;
    private final long revision;
    private final Path directory;
    private final int environment;
    private record Read(String status, SearchFragmentFile.Candidate file) {}
    private static final Read LATE = new Read("late", null);
    private final CompletableFuture<Read> candidate;
    private final String language;

    static SearchOrderCache prefetch(long generation, long revision) {
        if (!ENABLED || !JeiOptFeatureFlags.backgroundSort()) {
            return null;
        }
        try (var phase = StartupProfile.phase("search-order-prefetch")) {
            if (phase != null) phase.detail = "revision=" + revision;
            return new SearchOrderCache(generation, revision);
        } catch (RuntimeException | LinkageError unavailable) {
            ModInfo.LOGGER.debug("Skipping search order prefetch", unavailable);
            return null;
        }
    }

    private SearchOrderCache(long generation, long revision) {
        this.generation = generation;
        this.revision = revision;
        directory = FMLPaths.GAMEDIR.get().resolve(".justenoughthreads");
        language = ClientContext.language();
        environment = Objects.hash(ModList.class.getName(), version("forge"), version("neoforge"),
            version("minecraft"), version(ModInfo.MOD_ID), version("jei"), version("jecharacters"), language);
        candidate = JeiOptExecutors.supplyAsync(this::read);
        JeiOptRuntimeState.track(generation, candidate);
    }

    private Read read() {
        try (var phase = StartupProfile.phase("search-order-read")) {
            Read result;
            try {
                if (!current()) result = new Read("retired", null);
                else {
                    var file = SearchFragmentFile.inspect(directory);
                    result = new Read(file.status(), file.candidate());
                }
            } catch (IOException | RuntimeException unavailable) {
                ModInfo.LOGGER.debug("Cannot read search order candidate", unavailable);
                result = new Read("io-error", null);
            }
            if (phase != null) {
                phase.generation = generation;
                phase.detail = result.status;
                phase.count = result.file == null ? 0 : result.file.positions().length;
            }
            return result;
        }
    }

    /** Recheck on the client, never from the worker. */
    public boolean matchesLanguage(String current) {
        return language.equals(current);
    }

    private static String version(String id) {
        return ModList.get().getModContainerById(id)
            .map(mod -> mod.getModInfo().getVersion().toString()).orElse("");
    }

    private boolean current() {
        return JeiOptRuntimeState.isCurrent(generation) && ResourceRevision.current() == revision
            && !Thread.currentThread().isInterrupted();
    }

    /** Runs on the existing sort worker with frozen ranks. No game objects are read here. */
    public long[] sort(long[] keys, String backend) {
        int context = 31 * environment + backend.hashCode();
        Read read;
        if (!SearchFragments.eligible(keys.length)) read = new Read("size", null);
        else if (!current()) read = new Read("retired", null);
        else {
            try {
                read = candidate.getNow(LATE);
            } catch (CancellationException | CompletionException failed) {
                read = new Read("cancelled", null);
            }
        }
        var prior = read.file;
        int[] positions = prior != null && prior.context() == context ? prior.positions() : null;
        String reason = prior != null && positions == null ? "context" : read.status;
        SearchFragments.Order result;
        try (var phase = StartupProfile.phase("search-order-repair")) {
            result = SearchFragments.sort(keys, positions);
            if (positions != null) reason = result.reused() == 0 ? "dirty"
                : result.reused() == keys.length && positions.length == keys.length ? "hit" : "partial";
            if (phase != null) {
                phase.generation = generation;
                phase.count = result.reused();
                phase.detail = reason + " rows=" + keys.length + " backend=" + backend;
            }
        }
        if (StartupProfile.ENABLED) {
            ModInfo.LOGGER.info("JET search order rows={} reused={} backend={} result={} revision={} generation={}",
                keys.length, result.reused(), backend, reason, revision, generation);
        }
        // Never race a pending read, rewrite on cancellation, or treat a read error as a missing file.
        if (current() && switch (reason) {
            case "missing", "corrupt", "context", "dirty", "partial" -> true;
            default -> false;
        }) save(context, result);
        return result.keys();
    }

    private void save(int context, SearchFragments.Order result) {
        try {
            // The completed array belongs to the sort plan and is never mutated afterwards.
            var save = JeiOptExecutors.runAsync(() -> {
                try (var phase = StartupProfile.phase("search-order-write")) {
                    String status;
                    try {
                        status = !current() ? "retired"
                            : SearchFragmentFile.write(directory, context, result.positions(), this::current) ? "saved" : "skipped";
                    } catch (IOException | RuntimeException unavailable) {
                        status = "io-error";
                        ModInfo.LOGGER.debug("Cannot update search order candidate", unavailable);
                    }
                    if (phase != null) {
                        phase.generation = generation;
                        phase.detail = status;
                        phase.count = result.keys().length;
                    }
                }
            });
            JeiOptRuntimeState.track(generation, save);
        } catch (RuntimeException unavailable) {
            ModInfo.LOGGER.debug("Skipping search order save", unavailable);
        }
    }
}

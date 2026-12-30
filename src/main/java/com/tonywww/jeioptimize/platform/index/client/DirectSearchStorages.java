package com.tonywww.jeioptimize.platform.index.client;

import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import com.tonywww.jeioptimize.platform.mixin.accessor.ElementSearchStorageAccessor;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.search.ElementPrefixParser;
import mezz.jei.gui.search.ElementSearch;
import mezz.jei.gui.search.IElementSearch;

import java.lang.management.ManagementFactory;
import java.lang.reflect.InvocationTargetException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

/** Client-owned handles into one search. A reload can replace the searchables during extraction. */
public final class DirectSearchStorages {
    private DirectSearchStorages() {}

    public static List<Index> storagesOf(Object search) {
        if (!(search instanceof ElementSearchStorageAccessor access)) {
            return List.of();
        }
        Map<Object, Object> owners = access.jeiopt$prefixedSearchables();
        List<Index> indexes = new ArrayList<>();
        for (var entry : owners.entrySet()) {
            Object searchable = entry.getValue();
            if (searchable == null || !searchable.getClass().getName().equals("mezz.jei.common.search.PrefixedSearchable")) {
                continue;
            }
            try {
                Object storage = searchable.getClass().getMethod("getSearchStorage").invoke(searchable);
                Object lucene = LuceneStorage.unwrap(storage);
                if (lucene != null) {
                    indexes.add(new Index(owners, entry.getKey(), searchable, lucene));
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
                // Leave an unrecognized storage to JEI's ordinary lazy refresh.
            }
        }
        return indexes;
    }

    /** Also used by the standalone storage probe. Unknown implementations are never queried. */
    public static void flush(Object storage) {
        Object lucene = LuceneStorage.unwrap(storage);
        if (lucene != null) {
            LuceneStorage.refresh(lucene);
        }
    }

    public static final class Index {
        private final Map<Object, Object> owners;
        private final Object prefix;
        private final Object searchable;
        private final Object lucene;
        private final String label;
        private int sampledAt;
        private int sampleAgain;

        private Index(Map<Object, Object> owners, Object prefix, Object searchable, Object lucene) {
            this.owners = owners;
            this.prefix = prefix;
            this.searchable = searchable;
            this.lucene = lucene;
            this.label = StartupProfile.active() ? prefixLabel(prefix) : null;
        }

        public void flush() {
            if (owners.get(prefix) == searchable) {
                LuceneStorage.refresh(lucene);
            }
        }

        /** Only byte-size sampling is deferred. The absolute key limit is checked every tick. */
        private boolean due(int target, boolean adaptive) {
            List<?> pending = LuceneStorage.pending(lucene);
            int count = pending.size();
            if (count < 4_096) {
                return false;
            }
            if (count >= target) {
                return true;
            }
            if (adaptive && count >= sampledAt && count < sampleAgain) {
                return false;
            }
            long bytes = LuceneStorage.estimatedBytes(pending);
            long threshold = target * 48L;
            if (adaptive && bytes > 0 && bytes < threshold) {
                // Recheck near the predicted crossing, or within another 1024 keys if the
                // workload changes. A final refresh is mandatory even when below target.
                sampledAt = count;
                sampleAgain = count + (int) Math.min(1024L, 1L + count * (threshold - bytes) / (2 * bytes));
            }
            return bytes >= threshold;
        }

        private static String prefixLabel(Object prefix) {
            try {
                Object value = prefix.getClass().getMethod("getPrefix").invoke(prefix);
                return Character.valueOf((char) 0).equals(value) ? "name" : String.valueOf(value);
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                return "?";
            }
        }

        public void describe(StartupProfile.Phase phase) {
            List<?> keys = LuceneStorage.pending(lucene);
            phase.count = keys.size();
            phase.detail = lucene.getClass().getSimpleName() + " prefix=" + label
                + " estimatedBytes=" + LuceneStorage.estimatedBytes(keys);
        }
    }

    public static BooleanSupplier prepare(Object search, long generation, int budgetMs) {
        List<Index> indexes = storagesOf(search);
        if (indexes.isEmpty()) {
            return null;
        }
        LuceneStorage.warmOnce(generation);
        return Boolean.getBoolean("jet.disableLuceneSlicing") ? null : new Slices(indexes, budgetMs);
    }

    /** One large write at a tick boundary. Small indexes get exactly one final refresh. */
    private static final class Slices implements BooleanSupplier {
        private final List<Index> indexes;
        private final long revision = ResourceRevision.current();
        private final long budget;
        private final boolean adaptive = JeiOptFeatureFlags.adaptiveScheduling();
        private int targetKeys = 24_000;
        private long perKey;

        Slices(List<Index> indexes, int budgetMs) {
            this.indexes = indexes;
            this.budget = Math.max(1, budgetMs) * 1_000_000L;
        }

        @Override
        public boolean getAsBoolean() {
            if (revision != ResourceRevision.current()) {
                return false;
            }
            for (Index index : indexes) {
                if (index.owners.get(index.prefix) != index.searchable) {
                    continue;
                }
                if (!index.due(targetKeys, adaptive)) {
                    continue;
                }
                int count = LuceneStorage.pending(index.lucene).size();
                index.sampledAt = index.sampleAgain = 0;
                long cpu = cpuTime();
                long start = System.nanoTime();
                try (var phase = StartupProfile.phase("partial-flush")) {
                    if (phase != null) {
                        index.describe(phase);
                    }
                    index.flush();
                }
                long elapsed = System.nanoTime() - start;
                long used = cpu < 0 ? 0 : cpuTime() - cpu;
                // On coarse clocks a short write can measure zero CPU. Keep the wall deadline as a guard.
                if (adaptive) {
                    long sample = Math.max(1L, Math.max(used, elapsed / 2) / count);
                    perKey = perKey == 0 ? sample : (perKey * 3 + sample) / 4;
                    // Aim below the budget. Bound the effect of one cold Lucene initialization.
                    long projected = budget * 3 / 4 / perKey;
                    int next = (int) Math.max(targetKeys * 3 / 4L, Math.min(targetKeys * 5 / 4L, projected));
                    targetKeys = Math.max(12_000, Math.min(32_000, next));
                } else if (used > budget || elapsed > budget * 2) {
                    targetKeys = Math.max(12_000, targetKeys * 3 / 4);
                } else if (elapsed < budget / 2) {
                    targetKeys = Math.min(32_000, targetKeys * 5 / 4);
                }
                return true;
            }
            return false;
        }

        private static long cpuTime() {
            var threads = ManagementFactory.getThreadMXBean();
            return threads.isCurrentThreadCpuTimeSupported() && threads.isThreadCpuTimeEnabled()
                ? threads.getCurrentThreadCpuTime() : -1;
        }
    }

    /** JEI's own synchronous search over the full list, used when the budgeted build fails. */
    public static IElementSearch createSearch(ElementPrefixParser parser, Collection<IListElementInfo<?>> infos,
        IIngredientManager ingredientManager) {
        try {
            return ElementSearch.class.getConstructor(ElementPrefixParser.class, Collection.class, IIngredientManager.class)
                .newInstance(parser, infos, ingredientManager);
        } catch (InvocationTargetException failure) {
            throw rethrow(failure.getCause());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("JEI element search constructor changed", failure);
        }
    }

    private static RuntimeException rethrow(Throwable cause) {
        if (cause instanceof RuntimeException runtime) {
            return runtime;
        }
        if (cause instanceof Error error) {
            throw error;
        }
        return new IllegalStateException(cause);
    }
}

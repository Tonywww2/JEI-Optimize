package com.tonywww.jeioptimize.platform.index.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.index.PreparedSearchText;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.runtime.client.ClientContext;
import mezz.jei.common.Internal;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
//? if forge {
import net.minecraftforge.fml.ModList;
//?} else {
/*import net.neoforged.fml.ModList;
*///?}

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

/**
 * Extracts likely display names from the language table while plugins register ingredients and recipes.
 * Only a live JEI write may attach an ingredient to a prepared string. Item helpers, tags,
 * aliases, tooltips and all visibility checks run at the original point in the lifecycle.
 */
public final class OverlappedSearchText {
    private static final boolean REUSE_LINES = !Boolean.getBoolean("jet.disableSearchLineReuse");
    private static final boolean PREBUILD_NAMES = !Boolean.getBoolean("jet.disableNameIndexWorker");
    private static final AtomicReference<OverlappedSearchText> ACTIVE = new AtomicReference<>();
    private final long generation;
    private final long revision = ResourceRevision.current();
    private final CompletableFuture<Void> owner = new CompletableFuture<>();
    // Candidate dictionaries are client-only. Other threads can take a completed private tree.
    private Thread client;
    private PreparedSearchText prepared;
    private int modCursor;
    private Iterator<ResourceLocation> keys;
    private Language language;
    private boolean identifiers;
    private boolean reuseLines;
    private SearchOrderCache orderCache;
    private List<String> nameInputs;
    private int nameChars;
    private volatile CompletableFuture<NameIndex> buildingNames;
    private final AtomicReference<NameIndex> claimed = new AtomicReference<>();
    private volatile boolean nameStorageRequested;
    private boolean consuming;
    private int nameSets;
    private int identifierHits;
    private int tooltipHits;
    private int shortNameHits;
    private int displayHits;

    private OverlappedSearchText(long generation) {
        this.generation = generation;
    }

    public static void begin() {
        if (!JeiOptExecutors.isJeiStartThread() || !JeiOptCompatibilityState.isOverlappedTextSupported()
            || !JeiOptFeatureFlags.overlappedExtraction()
            || !JeiOptFeatureFlags.budgetedIngredientFilter()) {
            return;
        }
        long generation = JeiOptExecutors.currentJeiStartGeneration();
        OverlappedSearchText previous = ACTIVE.get();
        if (!JeiOptRuntimeState.isCurrent(generation) || (previous != null && previous.generation == generation)) {
            return;
        }
        OverlappedSearchText job = new OverlappedSearchText(generation);
        if (!ACTIVE.compareAndSet(previous, job)) {
            return;
        }
        job.owner.whenComplete((unused, failure) -> {
            if (failure != null) {
                ACTIVE.compareAndSet(job, null);
            }
        });
        JeiOptRuntimeState.track(generation, job.owner);
        JeiOptClientTickQueue.enqueueIndex(generation, job.owner, "prepare-text", job::step);
    }

    public static void clear(long generation) {
        OverlappedSearchText job = ACTIVE.get();
        if (job != null && generation == job.generation && ACTIVE.compareAndSet(job, null)) {
            boolean done = !job.owner.cancel(false) && !job.owner.isCompletedExceptionally();
            if (StartupProfile.ENABLED && done && job.prepared != null) {
                ModInfo.LOGGER.info("JET overlap names={} identifiers={} nameSets={} identifierHits={} tooltipHits={} shortNameHits={}"
                    + " displayCandidates={} displayHits={} nameIndexBound={} lineHits={} splitHits={} splitMisses={}",
                    job.prepared.nameCount(), job.prepared.registryKeyCount(), job.nameSets, job.identifierHits,
                    job.tooltipHits, job.shortNameHits, job.prepared.displayNameCount(), job.displayHits,
                    job.claimed.get() == null ? 0 : job.claimed.get().bound(), job.prepared.foldHits(),
                    job.prepared.splitHits(), job.prepared.splitMisses());
            }
        }
    }

    private boolean current() {
        return JeiOptRuntimeState.isCurrent(generation) && revision == ResourceRevision.current();
    }

    private boolean step() {
        if (ACTIVE.get() != this || !current() || !ClientContext.isSameThread()) {
            owner.cancel(false);
            return true;
        }
        try {
            long now = System.nanoTime();
            long deadline = Math.min(now + 1_000_000L, JeiOptClientTickQueue.sliceDeadline(now));
            if (!consuming && !prepareSlice(deadline)) {
                return false;
            }
            if (!consuming) {
                submitNames();
            }
            keys = null;
            language = null;
            nameInputs = null;
            owner.complete(null);
        } catch (RuntimeException | LinkageError error) {
            owner.completeExceptionally(error);
            ModInfo.LOGGER.debug("JEI Optimize skipped optional search text preparation", error);
        }
        return true;
    }

    private boolean prepareSlice(long deadline) {
        if (prepared == null) {
            Locale displayLocale = Locale.forLanguageTag(ClientContext.language().replace('_', '-'));
            prepared = new PreparedSearchText(Locale.getDefault(), displayLocale);
            client = Thread.currentThread();
        }
        if (keys == null) {
            var mods = ModList.get().getMods();
            while (modCursor < Math.min(2048, mods.size())) {
                var mod = mods.get(modCursor++);
                prepared.prepareMod(mod.getModId(), mod.getDisplayName());
                JeiOptClientTickQueue.processed(1);
                if (System.nanoTime() >= deadline) {
                    return false;
                }
            }
            var entries = BuiltInRegistries.ITEM.keySet();
            if (!indexedMode()) {
                return true;
            }
            Runtime runtime = Runtime.getRuntime();
            long headroom = runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory();
            if (entries.size() < 4096 || runtime.availableProcessors() < 3 || headroom < 256L * 1024 * 1024) {
                // Small packs and constrained machines keep only the short mod-name dictionaries.
                return true;
            }
            identifiers = identifiersEnabled();
            language = Language.getInstance();
            reuseLines = REUSE_LINES;
            if (entries.size() >= 8192) {
                orderCache = SearchOrderCache.prefetch(generation, revision);
            }
            if (PREBUILD_NAMES && legacyIndexAvailable()) {
                nameInputs = new ArrayList<>(1024);
            }
            keys = entries.iterator();
        }
        for (int i = 0; i < 512 && System.nanoTime() < deadline; i++) {
            boolean wantNames = language != null && !prepared.displayNamesFull();
            boolean wantKeys = identifiers && !prepared.registryKeysFull();
            if ((!wantNames && !wantKeys) || !keys.hasNext()) {
                return true;
            }
            ResourceLocation key = keys.next();
            JeiOptClientTickQueue.processed(1);
            if (key.getClass() == ResourceLocation.class) {
                if (wantKeys) {
                    prepared.prepareRegistryKey(key, key.toString());
                }
                if (wantNames) {
                    String suffix = key.getNamespace() + "." + key.getPath().replace('/', '.');
                    String display = language.getOrDefault("item." + suffix, "");
                    if (display.isEmpty()) {
                        display = language.getOrDefault("block." + suffix, "");
                    }
                    String folded = prepared.prepareDisplayName(display);
                    if (folded != null && nameInputs != null && !nameStorageRequested) {
                        if (nameChars + folded.length() > 96 * 1024 || nameInputs.size() >= 6144) {
                            submitNames();
                        } else {
                            nameInputs.add(folded);
                            nameChars += folded.length();
                        }
                    }
                }
            }
        }
        return false;
    }

    /** One bounded immutable batch. The client never accesses the tree until the worker releases it. */
    private void submitNames() {
        //? if <26.1 {
        if (nameInputs != null && !nameInputs.isEmpty() && !nameStorageRequested) {
            List<String> inputs = List.copyOf(nameInputs);
            nameInputs = null;
            buildingNames = JeiOptExecutors.supplyAsync(() -> {
                try (var phase = StartupProfile.phase("prepare-name-tree")) {
                    NameIndex index = new LegacyNameIndex();
                    int cursor = 0;
                    for (String input : inputs) {
                        if ((cursor++ & 63) == 0 && (nameStorageRequested || !current() || ACTIVE.get() != this
                            || Thread.currentThread().isInterrupted())) {
                            return null;
                        }
                        index.reserve(input);
                    }
                    if (phase != null) {
                        phase.count = cursor;
                    }
                    return index;
                }
            });
            JeiOptRuntimeState.track(generation, buildingNames);
        }
        //?}
    }

    /** Keep optional legacy API types out of the class loaded on newer JEI versions. */
    private interface NameIndex {
        void reserve(String text);
        Object storage();
        int bound();
    }

    //? if <26.1 {
    private static final class LegacyNameIndex implements NameIndex {
        private final SharedTextStorage<Object> storage =
            new SharedTextStorage<>(new mezz.jei.core.search.suffixtree.GeneralizedSuffixTree<>());

        @Override
        public void reserve(String text) {
            storage.reserve(text);
        }
        @Override public Object storage() { return storage; }
        @Override public int bound() { return storage.bound(); }
    }
    //?}

    private static boolean legacyIndexAvailable() {
        //? if <26.1 {
        if (JeiOptCompatibilityState.shareTooltipTexts() && !ModList.get().isLoaded("jecharacters")) {
            try {
                Class.forName("mezz.jei.core.search.suffixtree.GeneralizedSuffixTree", false,
                    OverlappedSearchText.class.getClassLoader());
                return true;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
                // New storage API. Only share normalized names.
            }
        }
        //?}
        return false;
    }

    private static boolean indexedMode() {
        try {
            java.lang.reflect.Method configs;
            try {
                configs = Internal.class.getMethod("getClientConfigs");
            } catch (NoSuchMethodException legacy) {
                configs = Internal.class.getMethod("getJeiClientConfigs");
            }
            var clientConfig = configs.getReturnType().getMethod("getClientConfig");
            for (var setting : clientConfig.getReturnType().getMethods()) {
                if (setting.getName().equals("lowMemorySlowSearchEnabled")
                    || setting.getName().equals("isLowMemorySlowSearchEnabled")) {
                    return !TooltipSearchAdapter.lowMemory(clientConfig.invoke(configs.invoke(null)));
                }
            }
            // Direct construction removed the low-memory toggle. No storage is instantiated here.
            Class.forName("mezz.jei.common.search.LuceneSearchStorage", false, OverlappedSearchText.class.getClassLoader());
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            return false;
        }
    }

    public static SearchOrderCache orderCache(long generation, long revision) {
        OverlappedSearchText job = ACTIVE.get();
        return job != null && job.client == Thread.currentThread() && job.generation == generation
            && job.revision == revision && job.current() ? job.orderCache : null;
    }

    public static Object claimNameStorage() {
        // The legacy filter constructor can run on the JEI start thread. It may take ownership
        // of a completed tree, but must never read the client's mutable candidate dictionaries.
        OverlappedSearchText job = ACTIVE.get();
        if (job == null || !job.current() || (!ClientContext.isSameThread()
            && (!JeiOptExecutors.isJeiStartThread() || JeiOptExecutors.currentJeiStartGeneration() != job.generation))) {
            return null;
        }
        job.nameStorageRequested = true;
        var future = job.buildingNames;
        if (future == null || !future.isDone() || future.isCompletedExceptionally()) {
            return null;
        }
        NameIndex ready = future.getNow(null);
        return ready != null && job.claimed.compareAndSet(null, ready) ? ready.storage() : null;
    }

    public static String lowercase(String liveText, Locale locale) {
        // Translators are also used during plugin registration. Do not end preparation on a lookup.
        OverlappedSearchText job = ACTIVE.get();
        if (job != null && job.client == Thread.currentThread() && job.current()) {
            String folded = job.prepared.displayName(liveText, locale);
            if (folded != null) {
                if (StartupProfile.ENABLED) {
                    job.displayHits++;
                }
                return folded;
            }
            if (job.reuseLines && job.consuming) {
                return job.prepared.lowercaseLine(liveText, locale);
            }
        }
        return liveText.toLowerCase(locale);
    }

    public static String[] words(Pattern pattern, CharSequence input) {
        OverlappedSearchText job = ACTIVE.get();
        return job != null && job.client == Thread.currentThread() && job.reuseLines && job.current()
            ? job.prepared.words(pattern, input) : pattern.split(input);
    }

    // A hint for the speculative pass only. JEI still checks the current prefix mode on every
    // actual search build. Do not allocate a registry-sized table for a disabled or unknown mode.
    private static boolean identifiersEnabled() {
        try {
            java.lang.reflect.Method configs;
            try {
                configs = Internal.class.getMethod("getClientConfigs");
            } catch (NoSuchMethodException legacy) {
                configs = Internal.class.getMethod("getJeiClientConfigs");
            }
            var filter = configs.getReturnType().getMethod("getIngredientFilterConfig");
            Object config = filter.invoke(configs.invoke(null));
            Object mode;
            //? if >=26.1 {
            /*var setting = filter.getReturnType().getMethod("identifierSearchMode");
            mode = setting.getReturnType().getMethod("get").invoke(setting.invoke(config));
            *///?} else {
            try {
                var getter = filter.getReturnType().getMethod("getResourceLocationSearchMode");
                mode = getter.invoke(config);
            } catch (NoSuchMethodException modern) {
                var setting = filter.getReturnType().getMethod("resourceLocationSearchMode");
                mode = setting.getReturnType().getMethod("get").invoke(setting.invoke(config));
            }
            //?}
            return mode instanceof Enum<?> value
                && ("ENABLED".equals(value.name()) || "REQUIRE_PREFIX".equals(value.name()));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    /** Stop speculative work at first use. A partial warm-up is usable without a wait or join. */
    private static OverlappedSearchText acquire() {
        OverlappedSearchText job = ACTIVE.get();
        if (job == null || job.client != Thread.currentThread() || !job.current()) {
            return null;
        }
        job.consuming = true;
        return job;
    }

    public static List<String> abbreviations(String name) {
        OverlappedSearchText job = acquire();
        if (job == null) {
            return null;
        }
        List<String> result = job.prepared.abbreviations(name);
        if (StartupProfile.ENABLED && result != null) {
            job.shortNameHits++;
        }
        return result;
    }

    public static boolean normalizeNames(Set<String> names, Set<String> output, Locale locale) {
        OverlappedSearchText job = acquire();
        if (job != null && job.prepared.normalizeNames(names, output, locale)) {
            if (StartupProfile.ENABLED) {
                job.nameSets++;
            }
            return true;
        }
        return false;
    }

    public static String registryKeyText(ResourceLocation key) {
        OverlappedSearchText job = acquire();
        if (job != null) {
            String result = job.prepared.registryKeyText(key);
            if (result != null) {
                if (StartupProfile.ENABLED) {
                    job.identifierHits++;
                }
                return result;
            }
        }
        return key.toString();
    }

    public static String tooltipExclusion(String name, Locale locale) {
        OverlappedSearchText job = acquire();
        if (job != null && Locale.ENGLISH.equals(locale)) {
            String result = job.prepared.lowercaseEnglish(name);
            if (result != null) {
                if (StartupProfile.ENABLED) {
                    job.tooltipHits++;
                }
                return result;
            }
        }
        return name.toLowerCase(locale);
    }
}

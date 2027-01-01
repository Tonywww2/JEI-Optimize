package com.tonywww.jeioptimize.platform.index.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.mixin.accessor.ElementSearchStorageAccessor;
import com.tonywww.jeioptimize.platform.runtime.client.ClientContext;
//? if forge {
import net.minecraftforge.fml.ModList;
//?}

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.zip.CRC32;

/** Opt-in for the examined direct JEI + JECharacters combination only. */
public final class JecSearchBuild {
    private static final String STORAGE = "me.towdium.jecharacters.JechSearchStorage";
    private static final String SEARCH = "mezz.jei.common.search.";
    private static final String PHONIN = "dev.vfyjxf.phonin.search.";
    private static final boolean ENABLED = Boolean.getBoolean("jet.experimentalJecIndex")
        && !Boolean.getBoolean("jet.disableNextGeneration");

    /** An optional interface implemented only when all three tree call sites are known. */
    public interface Target {
        boolean jet$attachSearchRoute(JecTreeWriter.Route route);
    }

    private final JecTreeWriter writer;
    private final Scope scope;
    private boolean logged;

    private JecSearchBuild(long generation, long revision) {
        writer = new JecTreeWriter(JeiOptExecutors::runAsync, () ->
            JeiOptRuntimeState.isCurrent(generation) && revision == ResourceRevision.current());
        scope = writer::end;
    }

    public interface Scope extends AutoCloseable {
        @Override void close();
    }

    public Scope enter() {
        writer.begin();
        return scope;
    }

    public boolean canCapture() {
        return writer.canCapture();
    }

    public boolean finish() {
        boolean done = writer.finish();
        if (done && !logged && StartupProfile.ENABLED) {
            logged = true;
            ModInfo.LOGGER.info("JET JECharacters ordered writer {}", writer.summary());
        }
        return done;
    }

    public void cancel() {
        writer.cancel();
    }

    public static JecSearchBuild prepare(Object search, long generation, int elementCount) {
        if (!ENABLED || !(search instanceof ElementSearchStorageAccessor access)
            || elementCount < 8_192 || elementCount > 120_000 || !ClientContext.isSameThread()
            || !JeiOptRuntimeState.isCurrent(generation)) return null;
        Runtime runtime = Runtime.getRuntime();
        if (runtime.availableProcessors() < 3
            || runtime.maxMemory() - runtime.totalMemory() + runtime.freeMemory() < 512L * 1024 * 1024) return null;
        try {
            if (!supportedVersions()) return null;
            var job = new JecSearchBuild(generation, ResourceRevision.current());
            var unique = new IdentityHashMap<Target, JecTreeWriter.Route>();
            var owners = access.jeiopt$prefixedSearchables();
            if (owners.size() > 32) return null;
            for (Object searchable : owners.values()) {
                if (searchable == null || !(SEARCH + "PrefixedSearchable").equals(searchable.getClass().getName())) continue;
                Object storage = searchable.getClass().getMethod("getSearchStorage").invoke(searchable);
                if (storage == null) continue;
                if ((SEARCH + "LimitedStringStorage").equals(storage.getClass().getName())) {
                    storage = field(storage, "backingStorage");
                }
                if (storage == null || !(SEARCH + "RemovalFallbackSearchStorage").equals(storage.getClass().getName())) continue;
                Object delegate = field(storage, "delegate");
                if (!(delegate instanceof Target target) || !STORAGE.equals(delegate.getClass().getName())
                    || unique.containsKey(target)) continue;
                Object tree = field(delegate, "tree");
                if (!PHONIN.concat("TreeSearcher").equals(tree.getClass().getName())
                    || !(field(tree, "objects") instanceof ArrayList<?> entries) || !entries.isEmpty()) return null;
                if (unique.isEmpty() && !verifiedClasses(tree.getClass())) return null;
                Field engine = tree.getClass().getDeclaredField("engine");
                Field mode = tree.getClass().getDeclaredField("mode");
                if (!engine.trySetAccessible() || !mode.trySetAccessible()) return null;
                Object stage = tree.getClass().getConstructor(engine.getType(), mode.getType())
                    .newInstance(engine.get(tree), mode.get(tree));
                MethodHandle put = MethodHandles.lookup().unreflect(tree.getClass().getMethod("put", String.class, Object.class))
                    .asType(MethodType.methodType(void.class, Object.class, String.class, Object.class));
                unique.put(target, job.writer.attach(tree, stage, (receiver, key, value) -> insert(put, receiver, key, value)));
            }
            if (unique.isEmpty()) return null;
            for (var entry : unique.entrySet()) {
                if (!entry.getKey().jet$attachSearchRoute(entry.getValue())) {
                    job.cancel();
                    return null;
                }
            }
            return job;
        } catch (ReflectiveOperationException | java.io.IOException | RuntimeException | LinkageError unavailable) {
            ModInfo.LOGGER.debug("JECharacters ordered writer unavailable", unavailable);
            return null;
        }
    }

    private static boolean supportedVersions() {
        //? if forge {
        var mods = ModList.get();
        return mods != null && mods.getModContainerById("jecharacters")
            .map(mod -> "5.1.0".equals(mod.getModInfo().getVersion().toString())).orElse(false)
            && mods.getModContainerById("jei")
                .map(mod -> "15.74.0.228".equals(mod.getModInfo().getVersion().toString())).orElse(false);
        //?} else {
        /*return false;
        *///?}
    }

    private static Object field(Object instance, String name) throws ReflectiveOperationException {
        Field field = instance.getClass().getDeclaredField(name);
        if (!field.trySetAccessible()) throw new IllegalAccessException(name);
        return field.get(instance);
    }

    /** Pin the original class resources for the private trie implementation, including its insertion guide. */
    static boolean verifiedClasses(Class<?> type) throws java.io.IOException {
        return matches(type, "TreeSearcher", 0x2bcea3ecL) && matches(type, "TreeSearcher$1", 0x858cb1cbL)
            && matches(type, "Compressor", 0x233769dfL) && matches(type, "CodepointTrie", 0x65b78321L)
            && matches(type, "CodepointTrie$1", 0x751f784eL) && matches(type, "CodepointTrie$Bucket", 0x6d29a81dL)
            && matches(type, "CodepointTrie$BucketIndex", 0xe1da351cL) && matches(type, "CodepointTrie$Guide", 0xf5d5c4ccL)
            && matches(type, "CodepointTrie$NDense", 0x451fe262L) && matches(type, "CodepointTrie$NMap", 0xbfa7f9d6L)
            && matches(type, "CodepointTrie$NSlice", 0xf751557bL) && matches(type, "CodepointTrie$Node", 0x979e0117L);
    }

    private static boolean matches(Class<?> type, String name, long expected) throws java.io.IOException {
        try (var input = type.getResourceAsStream(name + ".class")) {
            if (input == null) return false;
            var crc = new CRC32();
            byte[] bytes = input.readNBytes(65_537);
            if (bytes.length > 65_536) return false;
            crc.update(bytes);
            return crc.getValue() == expected;
        }
    }

    private static void insert(MethodHandle put, Object receiver, String name, Object entry) {
        try {
            put.invokeExact(receiver, name, entry);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}

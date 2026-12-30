package com.tonywww.jeioptimize.platform.index.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;

import java.io.Closeable;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Optional adapter for JEI's in-memory Lucene implementation. Never probe a plugin with a synthetic query. */
final class LuceneStorage {
    private static final String PACKAGE = "mezz.jei.common.search.";
    private static final AtomicBoolean STARTED = new AtomicBoolean();
    private static final Access ACCESS = resolve();

    private LuceneStorage() {}

    private record Access(Class<?> type, Method refresh, Field pending, Field key, Method length, Field backing) {}

    private static Access resolve() {
        try {
            ClassLoader loader = LuceneStorage.class.getClassLoader();
            Class<?> type = Class.forName(PACKAGE + "LuceneSearchStorage", false, loader);
            Method refresh = type.getDeclaredMethod("refresh");
            if (Modifier.isStatic(refresh.getModifiers()) || refresh.getReturnType() != void.class
                || !refresh.trySetAccessible()) {
                return null;
            }
            Field pending = field(type, "pending");
            Class<?> entry = Class.forName(type.getName() + "$Entry", false, loader);
            Field key = field(entry, "key");
            Method length = type.getDeclaredMethod("getUtf8Length", String.class);
            if (pending.getType() != ArrayList.class || key.getType() != String.class
                || !Modifier.isStatic(length.getModifiers()) || length.getReturnType() != int.class
                || !length.trySetAccessible()) {
                return null;
            }
            Field backing = null;
            try {
                backing = field(Class.forName(PACKAGE + "LimitedStringStorage", false, loader), "backingStorage");
            } catch (ReflectiveOperationException | SecurityException ignored) {
                // Unwrapped Lucene indexes can still be handled independently.
            }
            return new Access(type, refresh, pending, key, length, backing);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            return null;
        }
    }

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        if (!field.trySetAccessible()) {
            throw new IllegalAccessException(name);
        }
        return field;
    }

    static Object unwrap(Object storage) {
        if (ACCESS == null || storage == null) {
            return null;
        }
        Field wrapper = ACCESS.backing();
        if (wrapper != null && storage.getClass() == wrapper.getDeclaringClass()) {
            try {
                storage = wrapper.get(storage);
            } catch (IllegalAccessException unsupported) {
                return null;
            }
        }
        return storage != null && storage.getClass() == ACCESS.type() ? storage : null;
    }

    static List<?> pending(Object storage) {
        try {
            return (List<?>) ACCESS.pending().get(storage);
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException(failure);
        }
    }

    /** Sample at most 16 pending keys, including non-ASCII data, without materializing encoded strings. */
    static long estimatedBytes(List<?> pending) {
        int size = pending.size();
        int samples = Math.min(size, 16);
        long bytes = 0;
        try {
            for (int i = 0; i < samples; i++) {
                Object entry = pending.get((int) ((2L * i + 1) * size / (2 * samples)));
                bytes += (int) ACCESS.length().invoke(null, ACCESS.key().get(entry));
            }
        } catch (ReflectiveOperationException | RuntimeException invalid) {
            return -1;
        }
        return samples == 0 ? 0 : bytes * size / samples;
    }

    static void refresh(Object storage) {
        try {
            ACCESS.refresh().invoke(storage);
        } catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof Error error) {
                throw error;
            }
            throw cause instanceof RuntimeException runtime ? runtime : new IllegalStateException(cause);
        } catch (IllegalAccessException failure) {
            throw new IllegalStateException(failure);
        }
    }

    /** Only the generation and class metadata cross threads. Never wait on this best-effort task. */
    static void warmOnce(long generation) {
        if (ACCESS == null || !Boolean.getBoolean("jet.luceneWarmup") || !JeiOptRuntimeState.isCurrent(generation)
            || !STARTED.compareAndSet(false, true)) {
            return;
        }
        try {
            var task = JeiOptExecutors.runAsync(() -> {
                if (!JeiOptRuntimeState.isCurrent(generation)) {
                    return;
                }
                try (var phase = StartupProfile.phase("lucene-warmup")) {
                    warmIsolated();
                } catch (ReflectiveOperationException | IOException | RuntimeException | LinkageError failure) {
                    ModInfo.LOGGER.debug("Skipped isolated JEI Lucene initialization", failure);
                }
            });
            JeiOptRuntimeState.track(generation, task);
        } catch (RuntimeException | LinkageError failure) {
            ModInfo.LOGGER.debug("Could not schedule isolated JEI Lucene initialization", failure);
        }
    }

    private static void warmIsolated() throws ReflectiveOperationException, IOException {
        Class<?> type = ACCESS.type();
        Field directory = field(type, "directory");
        Field reader = field(type, "reader");
        Object scratch = type.getConstructor().newInstance();
        try (Closeable ignored = (Closeable) directory.get(scratch)) {
            try {
                type.getMethod("put", String.class, Object.class).invoke(scratch, "jet startup", 1);
                type.getMethod("getSearchResults", String.class, Consumer.class)
                    .invoke(scratch, "start", (Consumer<Object>) matches -> {});
            } finally {
                if (reader.get(scratch) instanceof Closeable opened) {
                    opened.close();
                }
            }
        }
    }
}

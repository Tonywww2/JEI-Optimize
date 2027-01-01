package com.tonywww.jeioptimize.platform.index.client;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.concurrent.atomic.AtomicReference;

public final class DeferredNativeSearchStorage implements InvocationHandler {
    private static final ThreadLocal<List<DeferredNativeSearchStorage>> CAPTURE = new ThreadLocal<>();
    private final Thread owner = Thread.currentThread();
    private final Method put;
    private final Method build;
    private Object builder;
    private Object storage;
    private Detached detached;
    private List<Addition> additions;
    private record Addition(Method method, Object[] arguments) {}
    private boolean discarded;
    private int entries;

    public DeferredNativeSearchStorage(Object builder, Class<?> builderType) throws ReflectiveOperationException {
        this.builder = builder;
        this.put = builderType.getMethod("put", String.class, Object.class);
        this.build = builderType.getMethod("build");
    }

    public Object proxy(Class<?> storageType) {
        return Proxy.newProxyInstance(storageType.getClassLoader(), new Class<?>[]{storageType}, this);
    }

    public static <T> Captured<T> capture(Supplier<T> action) {
        if (CAPTURE.get() != null) {
            throw new IllegalStateException("Nested native search builder capture");
        }
        List<DeferredNativeSearchStorage> storages = new ArrayList<>();
        CAPTURE.set(storages);
        try {
            return new Captured<>(action.get(), List.copyOf(storages));
        } catch (RuntimeException | Error failure) {
            storages.forEach(DeferredNativeSearchStorage::discard);
            throw failure;
        } finally {
            CAPTURE.remove();
        }
    }

    public static Object defer(Object builder) {
        List<DeferredNativeSearchStorage> storages = CAPTURE.get();
        if (storages == null || !builder.getClass().getName().equals("mezz.jei.common.search.BakedSubstringIndexBuilder")) {
            return null;
        }
        try {
            ClassLoader loader = builder.getClass().getClassLoader();
            Class<?> builderType = Class.forName("mezz.jei.api.search.ISearchStorageBuilder", false, loader);
            Class<?> storageType = Class.forName("mezz.jei.api.search.ISearchStorage", false, loader);
            DeferredNativeSearchStorage deferred = new DeferredNativeSearchStorage(builder, builderType);
            Object proxy = deferred.proxy(storageType);
            storages.add(deferred);
            return proxy;
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Native search builder ABI changed", failure);
        }
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] arguments) throws Throwable {
        if (method.getDeclaringClass() == Object.class) {
            return switch (method.getName()) {
                case "equals" -> proxy == arguments[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "toString" -> "Deferred native JEI storage";
                default -> throw new IllegalStateException(method.getName());
            };
        }
        if (discarded) {
            throw new IllegalStateException("Native search build was discarded");
        }
        if (storage != null) {
            return call(method, storage, arguments);
        }
        if (method.getName().equals("put")) {
            checkOwner();
            if (detached != null) {
                // After handoff these are runtime additions. The worker has exclusive access to
                // the initial builder, and only the client will ever touch the mutable overlay.
                if (additions == null) additions = new ArrayList<>();
                additions.add(new Addition(method, arguments.clone()));
            } else {
                call(put, builder, arguments);
            }
            entries++;
            return null;
        }
        return switch (method.getName()) {
            case "getSearchResults", "getAllElements" -> null;
            case "statistics" -> "unpublished native builder";
            default -> throw new IllegalStateException("Unsupported pending storage method: " + method);
        };
    }

    /** Actual accepted strings, including multiple keys for one ingredient. */
    public int entries() {
        return entries;
    }

    public Class<?> builderClass() {
        checkOwner();
        return builder == null ? null : builder.getClass();
    }

    public static boolean audited(Class<?> type) {
        return type != null && NativeSealContract.supports(type);
    }

    public Detached detach() {
        checkOwner();
        if (!audited(builderClass())) throw new IllegalStateException("Unverified or unavailable native builder");
        detached = new Detached(builder, build, entries);
        builder = null;
        return detached;
    }

    /** No proxy, pending additions, filter or client state crosses the worker boundary. */
    public static final class Detached {
        private final AtomicReference<Object> target;
        private final Method method;
        private final int entries;

        private Detached(Object target, Method method, int entries) {
            this.target = new AtomicReference<>(target);
            this.method = method;
            this.entries = entries;
        }

        public int entries() { return entries; }

        public Ready seal() {
            Object owner = target.getAndSet(null);
            if (owner == null) throw new IllegalStateException("Builder was already consumed");
            return new Ready(this, complete(method, owner));
        }
    }

    public static final class Ready {
        private final Detached source;
        private final Object result;

        private Ready(Detached source, Object result) {
            this.source = source;
            this.result = result;
        }
    }

    public void install(Ready ready) {
        checkOwner();
        if (discarded || detached == null || ready.source != detached) {
            throw new IllegalStateException("Mismatched or stale native storage");
        }
        detached = null;
        try {
            if (additions != null) {
                for (var entry : additions) call(entry.method, ready.result, entry.arguments);
            }
            additions = null;
            storage = ready.result;
        } catch (Throwable failure) {
            discard();
            throw propagate(failure);
        }
    }

    public void finish() {
        checkOwner();
        if (discarded) { throw new IllegalStateException("Native search build was discarded"); }
        if (storage != null) { return; }
        if (detached != null) throw new IllegalStateException("Native builder belongs to a worker");
        try {
            storage = complete(build, builder);
            builder = null;
        } catch (RuntimeException | Error failure) {
            discard();
            throw failure;
        }
    }

    private static Object complete(Method method, Object target) {
        try {
            Object result = call(method, target, null);
            if (result == null) throw new IllegalStateException("Native builder returned null");
            return result;
        } catch (Throwable failure) {
            throw propagate(failure);
        }
    }

    private static RuntimeException propagate(Throwable failure) {
        if (failure instanceof Error error) throw error;
        return failure instanceof RuntimeException runtime ? runtime : new IllegalStateException(failure);
    }

    public void discard() {
        checkOwner();
        discarded = true;
        additions = null;
        detached = null;
        builder = null;
        storage = null;
    }

    private void checkOwner() {
        if (Thread.currentThread() != owner) {
            throw new IllegalStateException("Native builders must stay on their client owner thread");
        }
    }

    private static Object call(Method method, Object target, Object[] arguments) throws Throwable {
        try {
            return method.invoke(target, arguments);
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        }
    }

    public record Captured<T>(T value, List<DeferredNativeSearchStorage> storages) {
        public void finish() {
            storages.forEach(DeferredNativeSearchStorage::finish);
        }

        public void discard() {
            storages.forEach(DeferredNativeSearchStorage::discard);
        }
    }
}
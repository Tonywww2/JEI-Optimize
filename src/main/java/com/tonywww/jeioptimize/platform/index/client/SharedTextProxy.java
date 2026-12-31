package com.tonywww.jeioptimize.platform.index.client;

import com.tonywww.jeioptimize.core.ModInfo;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collection;
import java.util.function.Consumer;

/**
 * {@link SharedTextStorage} for JEI builds whose storages come from builders. Reflective because the 1.20.1 and
 * 1.21.1 builds compile against an older JEI.
 */
public final class SharedTextProxy implements InvocationHandler {
    private static final String STORAGE = "mezz.jei.api.search.ISearchStorage";
    private static final String ADAPTER = "mezz.jei.common.search.SearchStorageBuilderAdapter";
    private static final String REMOVAL = "mezz.jei.common.search.RemovalFallbackSearchStorage$Builder";

    private final SharedTexts<Object> texts = new SharedTexts<>();
    private final Object storage;
    private final Method put;

    private SharedTextProxy(Object storage, Class<?> storageType) throws ReflectiveOperationException {
        this.storage = storage;
        this.put = storageType.getMethod("put", String.class, Object.class);
    }

    /** Returns the builder to use instead of a new, still empty one. Unknown builders are returned as they are. */
    public static Object share(Object builder) {
        try {
            return replace(builder);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            ModInfo.LOGGER.warn("Kept the original tooltip search storage", unsupported);
            return builder;
        }
    }

    private static Object replace(Object builder) throws ReflectiveOperationException {
        Class<?> type = builder.getClass();
        if (type.getName().equals(REMOVAL)) {
            // JEI marks removed elements in this layer, so the shared lists belong below it.
            Field delegate = type.getDeclaredField("delegate");
            delegate.setAccessible(true);
            Object inner = delegate.get(builder);
            Object shared = replace(inner);
            if (shared == inner) {
                return builder;
            }
            Constructor<?> constructor = type.getDeclaredConstructor(delegate.getType());
            constructor.setAccessible(true);
            return constructor.newInstance(shared);
        }
        if (!type.getName().equals(ADAPTER)) {
            return builder;
        }
        Object storage = type.getMethod("build").invoke(builder);
        Class<?> storageType = Class.forName(STORAGE, false, type.getClassLoader());
        if (!SharedTexts.supports(storage) || supportsDeletion(storage, storageType)) {
            return builder;
        }
        Object shared = Proxy.newProxyInstance(storageType.getClassLoader(), new Class<?>[]{storageType},
            new SharedTextProxy(storage, storageType));
        return type.getConstructor(storageType).newInstance(shared);
    }

    /** Such a storage would be asked to remove elements it only knows as part of a list. */
    private static boolean supportsDeletion(Object storage, Class<?> storageType) throws ReflectiveOperationException {
        try {
            return (boolean) storageType.getMethod("supportsDeletion").invoke(storage);
        } catch (NoSuchMethodException older) {
            return false;
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public Object invoke(Object proxy, Method method, Object[] arguments) throws Throwable {
        switch (method.getName()) {
            case "put" -> texts.put((String) arguments[0], arguments[1], this::store);
            case "getSearchResults" -> call(method, arguments[0],
                SharedTexts.expand((Consumer<Collection<Object>>) arguments[1]));
            case "getAllElements" -> texts.all((Consumer<Collection<Object>>) arguments[0]);
            case "statistics" -> {
                return texts.statistics((String) call(method));
            }
            case "supportsDeletion" -> {
                return false;
            }
            case "equals" -> {
                return proxy == arguments[0];
            }
            case "hashCode" -> {
                return System.identityHashCode(proxy);
            }
            case "toString" -> {
                return "SharedTextStorage of " + storage;
            }
            default -> throw new UnsupportedOperationException(method.toString());
        }
        return null;
    }

    private void store(String text, Object elements) {
        try {
            call(put, text, elements);
        } catch (Throwable failure) {
            throw TooltipSearchBackend.propagate(failure);
        }
    }

    private Object call(Method method, Object... arguments) throws Throwable {
        try {
            return method.invoke(storage, arguments);
        } catch (InvocationTargetException failure) {
            throw failure.getCause();
        }
    }
}

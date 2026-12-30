package com.tonywww.jeioptimize.platform.index.client;

import com.tonywww.jeioptimize.platform.mixin.accessor.ElementSearchStorageAccessor;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.search.ElementPrefixParser;
import mezz.jei.gui.search.ElementSearch;
import mezz.jei.gui.search.IElementSearch;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.function.Consumer;

/**
 * Storage helpers for JEI builds that construct {@code ElementSearch} directly and store search strings
 * in Lucene.
 *
 * <p>JEI's Lucene storage only queues entries in {@code put} and writes the queue on the next search.
 * {@link #flush} searches for a token longer than Lucene's 32,766-byte term limit: the storage writes
 * its queue and then skips the query, because such a token can never match. Only the public
 * {@code ISearchStorage} method is used, so wrapped and plugin-provided storages are flushed the same way.
 */
public final class DirectSearchStorages {
    static final String FLUSH_TOKEN = "x".repeat(32_767);
    private static final Consumer<Object> IGNORE_RESULTS = ignored -> { };

    private DirectSearchStorages() {
    }

    /** The storage behind every index of a search, in JEI's index order. */
    public static List<Object> storagesOf(Object search) {
        if (!(search instanceof ElementSearchStorageAccessor access)) {
            return List.of();
        }
        List<Object> storages = new ArrayList<>();
        for (Object searchable : access.jeiopt$prefixedSearchables().values()) {
            try {
                Object storage = searchable.getClass().getMethod("getSearchStorage").invoke(searchable);
                if (storage != null) {
                    storages.add(storage);
                }
            } catch (InvocationTargetException failure) {
                throw rethrow(failure.getCause());
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("JEI searchable ABI changed", failure);
            }
        }
        return storages;
    }

    public static void flush(Object storage) {
        try {
            searchMethod(storage).invoke(storage, FLUSH_TOKEN, IGNORE_RESULTS);
        } catch (InvocationTargetException failure) {
            throw rethrow(failure.getCause());
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("JEI search storage ABI changed", failure);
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

    private static Method searchMethod(Object storage) throws ReflectiveOperationException {
        try {
            Class<?> api = Class.forName("mezz.jei.api.search.ISearchStorage", false, storage.getClass().getClassLoader());
            if (api.isInstance(storage)) {
                return api.getMethod("getSearchResults", String.class, Consumer.class);
            }
        } catch (ClassNotFoundException ignored) {
            // Older compile targets and tests have no search API; fall back to the storage's own method.
        }
        return storage.getClass().getMethod("getSearchResults", String.class, Consumer.class);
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

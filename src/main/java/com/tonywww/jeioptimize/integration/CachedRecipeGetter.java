package com.tonywww.jeioptimize.integration;

import java.lang.reflect.Method;
import java.util.Optional;

/** Caches a public, no-argument getter (including absence) without retaining mod classes. */
final class CachedRecipeGetter extends ClassValue<Optional<Method>> {
    private final String name;

    CachedRecipeGetter(String name) {
        this.name = name;
    }

    @Override
    protected Optional<Method> computeValue(Class<?> type) {
        try {
            return Optional.of(type.getMethod(name));
        } catch (NoSuchMethodException missing) {
            return Optional.empty();
        }
    }

    Object read(Object target) throws ReflectiveOperationException {
        Method method = get(target.getClass()).orElse(null);
        return method == null ? null : method.invoke(target);
    }
}

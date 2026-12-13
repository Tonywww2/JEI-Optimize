package com.tonywww.jeioptimize.instrumentation;

import com.tonywww.jeioptimize.JeiOptimize;
import com.tonywww.jeioptimize.runtime.JeiOptFilterBootstrap;
import com.tonywww.jeioptimize.runtime.JeiOptStartupProgressState;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.search.IElementSearch;
import net.minecraft.client.Minecraft;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/** Opt-in compatibility test. The benchmark owns the only reference to this check. */
final class IndexReloadCheck {
    private final Object filter;
    private final Set<Object> expected = Collections.newSetFromMap(new IdentityHashMap<>());
    private long initialRevision;
    private CompletableFuture<?> reload;

    IndexReloadCheck(Object filter, List<? extends IListElementInfo<?>> infos) {
        this.filter = filter;
        for (IListElementInfo<?> info : infos) {
            expected.add(info.getElement());
        }
    }

    void tick(Minecraft minecraft) {
        if (reload != null) {
            return;
        }
        var progress = JeiOptStartupProgressState.snapshot();
        if (progress.stage() == JeiOptStartupProgressState.Stage.INDEXING && progress.fraction() >= 0.1) {
            initialRevision = JeiOptFilterBootstrap.resourceRevision();
            JeiOptimize.LOGGER.info("JET benchmark reloading during indexing: progress={}, expected={}",
                progress.fraction(), expected.size());
            reload = minecraft.reloadResourcePacks().thenRun(() -> {
                if (JeiOptStartupProgressState.snapshot().stage() != JeiOptStartupProgressState.Stage.INDEXING) {
                    throw new IllegalStateException("Reload missed the indexing window. Reduce ingredientFilterBudgetMs");
                }
            });
        }
    }

    boolean verify() {
        if (reload == null) {
            throw new IllegalStateException("Indexing ended before the reload test could start");
        }
        if (!reload.isDone()) {
            return false;
        }
        reload.join();
        if (JeiOptFilterBootstrap.resourceRevision() <= initialRevision) {
            throw new IllegalStateException("JEI resource reload was not observed");
        }
        try {
            Set<Object> actual = Collections.newSetFromMap(new IdentityHashMap<>());
            var elements = ((IElementSearch) field("elementSearch")).getAllIngredients();
            actual.addAll(elements);
            if (expected.isEmpty() || elements.size() != expected.size() || actual.size() != expected.size()
                || !expected.containsAll(actual)) {
                throw new IllegalStateException("JEI search changed after reload: expected=" + expected.size()
                    + " actual=" + elements.size() + " unique=" + actual.size());
            }
            int cacheSize = -1;
            try {
                Map<?, ?> cache = (Map<?, ?>) field("elementInfoCache");
                cacheSize = cache.size();
                if (cacheSize != expected.size() || !cache.keySet().containsAll(expected)) {
                    throw new IllegalStateException("JEI info cache changed after reload: expected=" + expected.size()
                        + " actual=" + cacheSize);
                }
            } catch (NoSuchFieldException noCache) {
                // Factory-era JEI does not have a separate elementInfoCache.
            }
            JeiOptimize.LOGGER.info("JET benchmark index verified: ingredients={}, infoCache={}, missing=0",
                expected.size(), cacheSize);
            return true;
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not inspect JEI after reload", e);
        }
    }

    private Object field(String name) throws ReflectiveOperationException {
        var field = filter.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(filter);
    }
}

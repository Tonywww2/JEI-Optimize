package com.tonywww.jeioptimize.mixin;

import com.tonywww.jeioptimize.JeiOptimize;
import com.tonywww.jeioptimize.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.index.AsyncIngredientFilterBuilder;
import com.tonywww.jeioptimize.index.TooltipSearchShadow;
import com.tonywww.jeioptimize.instrumentation.JeiOptBenchmark;
import com.tonywww.jeioptimize.runtime.JeiOptExecutors;
import com.tonywww.jeioptimize.runtime.JeiOptFilterBootstrap;
import com.tonywww.jeioptimize.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.runtime.JeiOptStartupProgressState;
import mezz.jei.api.helpers.IColorHelper;
import mezz.jei.api.helpers.IModIdHelper;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IIngredientVisibility;
import mezz.jei.common.config.IClientConfig;
import mezz.jei.common.config.IClientToggleState;
import mezz.jei.common.config.IIngredientFilterConfig;
import mezz.jei.gui.filter.IFilterTextSource;
import mezz.jei.gui.ingredients.IngredientFilter;
import mezz.jei.gui.ingredients.IListElement;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.search.ElementPrefixParser;
import mezz.jei.gui.search.IElementSearch;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@Pseudo
@Mixin(targets = "mezz.jei.gui.ingredients.IngredientFilter", remap = false)
public abstract class IngredientFilterMixin {
    @Shadow
    private IElementSearch elementSearch;

    @Shadow
    @Final
    private ElementPrefixParser elementPrefixParser;

    @Shadow
    @Final
    private IIngredientManager ingredientManager;

    @Shadow
    @Final
    private IClientConfig clientConfig;

    @Shadow
    public abstract <V> void addIngredient(IListElementInfo<V> info);

    @Shadow
    public abstract void invalidateCache();

    @Shadow
    public abstract void rebuildItemFilter();

    @Invoker("notifyListenersOfChange")
    protected abstract void jeiopt$notifyTooltipReady();

    @Redirect(
        method = "<init>",
        at = @At(
            value = "INVOKE",
            target = "Lmezz/jei/gui/ingredients/IngredientFilter;addIngredient(Lmezz/jei/gui/ingredients/IListElementInfo;)V"
        )
    )
    private void jeiopt$skipIndividualAddDuringConstruction(IngredientFilter instance, IListElementInfo<?> ingredientInfo) {
        boolean deferToStartupThread = JeiOptFilterBootstrap.canDeferFilter() || JeiOptExecutors.isJeiStartThread()
            && JeiOptFeatureFlags.budgetedIngredientFilter();
        if (this.clientConfig.isLowMemorySlowSearchEnabled()
            || (!JeiOptFeatureFlags.batchIngredientFilterInit() && !deferToStartupThread)) {
            addIngredient(ingredientInfo);
        }
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void jeiopt$batchAddAfterConstruction(
        IFilterTextSource filterTextSource,
        IClientConfig clientConfig,
        IIngredientFilterConfig config,
        IIngredientManager ingredientManager,
        Comparator<?> ingredientComparator,
        List<IListElementInfo<?>> ingredients,
        IModIdHelper modIdHelper,
        IIngredientVisibility ingredientVisibility,
        IColorHelper colorHelper,
        IClientToggleState clientToggleState,
        CallbackInfo callbackInfo
    ) {
        if (this.clientConfig.isLowMemorySlowSearchEnabled()) {
            JeiOptimize.LOGGER.info("JEI Optimize retained JEI's low-memory ingredient search");
        } else if (JeiOptFilterBootstrap.canDeferTooltip()) {
            JeiOptBenchmark.watchFilter(this, ingredients);
            JeiOptFilterBootstrap.scheduleTooltip(ingredients, ingredientManager, ingredientVisibility,
                this.elementPrefixParser, this.elementSearch,
                () -> new mezz.jei.gui.search.ElementSearch(this.elementPrefixParser),
                () -> {
                    for (IListElementInfo<?> ingredient : ingredients) {
                        updateHiddenStateEquivalent(ingredient.getElement(), ingredientVisibility);
                    }
                    this.elementSearch.addAll(ingredients, ingredientManager);
                    return this.elementSearch;
                },
                search -> this.elementSearch = search,
                this::rebuildItemFilter,
                () -> { invalidateCache(); jeiopt$notifyTooltipReady(); });
        } else if (JeiOptFilterBootstrap.canDeferFilter()) {
            JeiOptBenchmark.watchFilter(this, ingredients);
            var pending = new JeiOptFilterBootstrap.Pending(ingredients, ingredientManager, elementSearch, List.of());
            JeiOptFilterBootstrap.scheduleNative(pending, AsyncIngredientFilterBuilder.visibilityRule(ingredientVisibility),
                elementPrefixParser, () -> {
                    IElementSearch fresh = new mezz.jei.gui.search.ElementSearch(elementPrefixParser);
                    fresh.addAll(ingredients, ingredientManager);
                    return fresh;
                }, search -> elementSearch = search, this::rebuildItemFilter,
                () -> { invalidateCache(); jeiopt$notifyTooltipReady(); });
        } else if (JeiOptExecutors.isJeiStartThread()
            && JeiOptFeatureFlags.budgetedIngredientFilter()) {
            jeiopt$scheduleAsyncBuild(ingredients, ingredientVisibility);
        } else if (JeiOptFeatureFlags.batchIngredientFilterInit()) {
            for (IListElementInfo<?> ingredient : ingredients) {
                updateHiddenStateEquivalent(ingredient.getElement(), ingredientVisibility);
            }
            TooltipSearchShadow.observeNativeBuild(ingredients, this.elementPrefixParser, () -> {
                elementSearch.addAll(ingredients, this.ingredientManager);
                return elementSearch;
            });
            invalidateCache();
        }

    }

    private void jeiopt$scheduleAsyncBuild(
        List<IListElementInfo<?>> ingredients,
        IIngredientVisibility ingredientVisibility
    ) {
        int total = ingredients.size();
        long generation = JeiOptRuntimeState.currentGeneration();
        int chunkSize = JeiOptFeatureFlags.ingredientFilterChunkSize();
        int chunkCount = (total + chunkSize - 1) / Math.max(1, chunkSize);
        IElementSearch targetSearch = this.elementSearch;
        CompletableFuture<IElementSearch> future = AsyncIngredientFilterBuilder.buildBudgetedAsync(
            ingredients,
            ingredientVisibility,
            targetSearch,
            (search, element) -> jeiopt$addElement(search, element, this.ingredientManager),
            chunkSize,
            generation,
            this.elementPrefixParser
        );
        long startNanos = System.nanoTime();
        JeiOptimize.LOGGER.info(
            "JEI Optimize budgeted ingredient filter build scheduled: {} ingredients in {} progress chunks",
            total,
            chunkCount
        );
        try {
            JeiOptExecutors.awaitJeiStartTask(future);
        } catch (RuntimeException | LinkageError e) {
            if (JeiOptExecutors.isJeiStartCancellation(e)
                || !JeiOptRuntimeState.isCurrent(generation)) {
                throw e;
            }
        }
        jeiopt$finalizeAsyncBuild(
            future,
            total,
            chunkCount,
            startNanos,
            generation
        );
    }

    private boolean jeiopt$finalizeAsyncBuild(
        CompletableFuture<IElementSearch> future,
        int total,
        int chunkCount,
        long startNanos,
        long generation
    ) {
        // This filter belongs to a JEI runtime that has already been torn down; publishing into it
        // would resurrect the previous world's item list.
        if (!JeiOptRuntimeState.isCurrent(generation)) {
            future.cancel(false);
            JeiOptimize.LOGGER.debug("JEI Optimize discarded a stale async ingredient filter build");
            return true;
        }
        if (!future.isDone()) {
            return false;
        }
        if (future.isCancelled()) {
            JeiOptStartupProgressState.fail(
                generation,
                new java.util.concurrent.CancellationException("JEI ingredient filter build was cancelled")
            );
            return true;
        }
        try {
            IElementSearch built = future.join();
            long publishStartNanos = System.nanoTime();
            this.elementSearch = built;
            this.invalidateCache();
            JeiOptStartupProgressState.markPublished(generation);
            JeiOptimize.LOGGER.info(
                "JEI Optimize budgeted ingredient filter build completed: {} ingredients ({} progress chunks, {} distinct uids) in {} ms; sidebar published in {} us",
                total,
                chunkCount,
                built.getAllIngredients().size(),
                (System.nanoTime() - startNanos) / 1_000_000L,
                (System.nanoTime() - publishStartNanos) / 1_000L
            );
        } catch (RuntimeException | LinkageError e) {
            JeiOptStartupProgressState.fail(generation, e);
            throw e;
        }
        return true;
    }

    private static <T> void jeiopt$addElement(
        IElementSearch search,
        IListElementInfo<T> element,
        IIngredientManager ingredientManager
    ) {
        search.add(element, ingredientManager);
    }

    private static void updateHiddenStateEquivalent(IListElement<?> element, IIngredientVisibility ingredientVisibility) {
        ITypedIngredient<?> typedIngredient = element.getTypedIngredient();
        boolean visible = ingredientVisibility.isIngredientVisible(typedIngredient);
        if (element.isVisible() != visible) {
            element.setVisible(visible);
        }
    }

}
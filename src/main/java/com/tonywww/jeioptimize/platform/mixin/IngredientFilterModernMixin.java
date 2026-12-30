package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.index.client.AsyncIngredientFilterBuilder;
import com.tonywww.jeioptimize.core.index.client.TooltipSearchShadow;
import com.tonywww.jeioptimize.core.publication.client.JeiOptFilterBootstrap;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.dev.client.JeiOptBenchmark;
import com.tonywww.jeioptimize.platform.index.client.DeferredNativeSearchStorage;
import com.tonywww.jeioptimize.platform.index.client.TooltipSearchAdapter;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IIngredientVisibility;
import mezz.jei.common.config.IClientConfig;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.search.ElementPrefixParser;
import mezz.jei.gui.search.IElementSearch;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Budgeted ingredient indexing for JEI builds that construct the whole index inside
 * {@code createElementSearch}. The redirect creates one empty search, then client ticks populate
 * that isolated instance before the filter can be published.
 *
 * <p>The mixin plugin selects a single filter variant from the installed JEI bytecode.
 * It verifies the exact constructor and search writer before applying this variant.
 */
@Pseudo
@Mixin(targets = "mezz.jei.gui.ingredients.IngredientFilter", remap = false)
public abstract class IngredientFilterModernMixin {
    @Unique
    private JeiOptFilterBootstrap.Pending jeiopt$pendingSearch;

    @Shadow
    private IElementSearch elementSearch;

    @Shadow
    @Final
    private IIngredientVisibility ingredientVisibility;

    @Shadow
    @Final
    private ElementPrefixParser elementPrefixParser;

    @Shadow
    @Final
    private IClientConfig clientConfig;

    @Shadow
    public abstract void invalidateCache();

    @Shadow
    public abstract void rebuildItemFilter();

    @Invoker("notifyListenersOfChange")
    protected abstract void jeiopt$notifyTooltipReady();

    @Invoker("createElementSearch")
    private static IElementSearch jeiopt$invokeCreateElementSearch(
        IClientConfig clientConfig,
        ElementPrefixParser elementPrefixParser,
        List<IListElementInfo<?>> elementInfos,
        IIngredientManager ingredientManager
    ) {
        throw new AssertionError("replaced by mixin");
    }

    @Redirect(
        method = "<init>(Lmezz/jei/gui/filter/IFilterTextSource;Lmezz/jei/common/config/IClientConfig;"
            + "Lmezz/jei/common/config/IIngredientFilterConfig;Lmezz/jei/api/runtime/IIngredientManager;"
            + "Ljava/util/Comparator;Ljava/util/List;Lmezz/jei/api/helpers/IModIdHelper;"
            + "Lmezz/jei/api/runtime/IIngredientVisibility;Lmezz/jei/api/helpers/IColorHelper;"
            + "Lmezz/jei/common/config/IClientToggleState;)V",
        at = @At(
            value = "INVOKE",
            target = "Lmezz/jei/gui/ingredients/IngredientFilter;createElementSearch("
                + "Lmezz/jei/common/config/IClientConfig;"
                + "Lmezz/jei/gui/search/ElementPrefixParser;"
                + "Ljava/util/List;"
                + "Lmezz/jei/api/runtime/IIngredientManager;)"
                + "Lmezz/jei/gui/search/IElementSearch;"
        )
    )
    // Not static: Mixin matches the handler's modifier against the enclosing constructor, not
    // against the redirected static call.
    private IElementSearch jeiopt$deferElementSearch(
        IClientConfig clientConfig,
        ElementPrefixParser elementPrefixParser,
        List<IListElementInfo<?>> elementInfos,
        IIngredientManager ingredientManager
    ) {
        if (TooltipSearchAdapter.lowMemory(clientConfig)) {
            return jeiopt$invokeCreateElementSearch(clientConfig, elementPrefixParser, elementInfos, ingredientManager);
        }
        if (!JeiOptFilterBootstrap.canDeferFilter() && (!JeiOptExecutors.isJeiStartThread()
            || !JeiOptFeatureFlags.budgetedIngredientFilter())) {
            return TooltipSearchShadow.observeNativeBuild(elementInfos, elementPrefixParser, () ->
                jeiopt$invokeCreateElementSearch(clientConfig, elementPrefixParser, elementInfos, ingredientManager));
        }
        if (JeiOptFilterBootstrap.canDeferFilter() && !JeiOptFilterBootstrap.canDeferTooltip()
            && !JeiOptFeatureFlags.tooltipSearchMetrics()) {
            var captured = DeferredNativeSearchStorage.capture(() -> jeiopt$invokeCreateElementSearch(
                clientConfig, elementPrefixParser, List.of(), ingredientManager));
            jeiopt$pendingSearch = new JeiOptFilterBootstrap.Pending(elementInfos, ingredientManager, captured.value(), captured.storages());
            return captured.value();
        }
        IElementSearch emptySearch = jeiopt$invokeCreateElementSearch(clientConfig, elementPrefixParser, List.of(), ingredientManager);
        jeiopt$pendingSearch = new JeiOptFilterBootstrap.Pending(elementInfos, ingredientManager, emptySearch, List.of());
        return emptySearch;
    }

    @Inject(method = "<init>(Lmezz/jei/gui/filter/IFilterTextSource;Lmezz/jei/common/config/IClientConfig;"
        + "Lmezz/jei/common/config/IIngredientFilterConfig;Lmezz/jei/api/runtime/IIngredientManager;"
        + "Ljava/util/Comparator;Ljava/util/List;Lmezz/jei/api/helpers/IModIdHelper;"
        + "Lmezz/jei/api/runtime/IIngredientVisibility;Lmezz/jei/api/helpers/IColorHelper;"
        + "Lmezz/jei/common/config/IClientToggleState;)V", at = @At("RETURN"))
    private void jeiopt$scheduleAsyncBuild(CallbackInfo callbackInfo) {
        JeiOptFilterBootstrap.Pending pending = jeiopt$pendingSearch;
        jeiopt$pendingSearch = null;
        if (pending == null) {
            return;
        }

        JeiOptBenchmark.watchFilter(this, pending.ingredients());
        if (JeiOptFilterBootstrap.canDeferTooltip()) {
            JeiOptFilterBootstrap.scheduleTooltip(pending.ingredients(), pending.ingredientManager(), this.ingredientVisibility,
                this.elementPrefixParser, pending.emptySearch(),
                () -> jeiopt$invokeCreateElementSearch(this.clientConfig, this.elementPrefixParser, List.of(), pending.ingredientManager()),
                () -> jeiopt$invokeCreateElementSearch(this.clientConfig, this.elementPrefixParser, pending.ingredients(), pending.ingredientManager()),
                search -> this.elementSearch = search,
                this::rebuildItemFilter,
                () -> { invalidateCache(); jeiopt$notifyTooltipReady(); });
            return;
        }

        boolean deferred = JeiOptFilterBootstrap.canDeferFilter();
        JeiOptFilterBootstrap.scheduleNative(pending, AsyncIngredientFilterBuilder.visibilityRule(ingredientVisibility),
            elementPrefixParser,
            () -> jeiopt$invokeCreateElementSearch(clientConfig, elementPrefixParser, pending.ingredients(), pending.ingredientManager()),
            search -> elementSearch = search, this::rebuildItemFilter,
            deferred ? () -> { invalidateCache(); jeiopt$notifyTooltipReady(); } : this::invalidateCache);
    }
}

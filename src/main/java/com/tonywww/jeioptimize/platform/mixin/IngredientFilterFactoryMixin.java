package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.index.client.AsyncIngredientFilterBuilder;
import com.tonywww.jeioptimize.core.publication.client.JeiOptFilterBootstrap;
import com.tonywww.jeioptimize.dev.client.JeiOptBenchmark;
import com.tonywww.jeioptimize.platform.index.client.DeferredNativeSearchStorage;
import com.tonywww.jeioptimize.platform.index.client.TooltipSearchAdapter;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.common.config.IClientConfig;
import mezz.jei.gui.ingredients.IListElement;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.ingredients.IngredientFilter;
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
 * Budgeted ingredient indexing for JEI builds whose filter constructor builds the whole search in the
 * private {@code createElementSearch(IClientConfig, ElementPrefixParser, List, IIngredientManager)} factory:
 * JEI 15.24-15.72, 19.42-19.67 and 29.43-29.50. The redirect hands JEI an empty search, and client ticks
 * fill it before the filter is published.
 *
 * <p>The three constructor shapes differ only in parameters this mixin never reads. Nothing here captures
 * constructor arguments; {@code JeiOptMixinPlugin} verifies the constructor, its single factory call and
 * every member used here before applying it.
 */
@Pseudo
@Mixin(targets = "mezz.jei.gui.ingredients.IngredientFilter", remap = false)
public abstract class IngredientFilterFactoryMixin {
    @Unique
    private JeiOptFilterBootstrap.Pending jeiopt$pendingSearch;
    @Unique
    private boolean jeiopt$deferVisibility;

    /** JEI 15.24-15.25. */
    private static final String COMPARATOR_CONSTRUCTOR = "<init>(Lmezz/jei/gui/filter/IFilterTextSource;"
        + "Lmezz/jei/common/config/IClientConfig;Lmezz/jei/common/config/IIngredientFilterConfig;"
        + "Lmezz/jei/api/runtime/IIngredientManager;Ljava/util/Comparator;Ljava/util/List;"
        + "Lmezz/jei/api/helpers/IModIdHelper;Lmezz/jei/api/runtime/IIngredientVisibility;"
        + "Lmezz/jei/api/helpers/IColorHelper;Lmezz/jei/api/search/ISearchStorageBuilderFactory;"
        + "Lmezz/jei/common/config/IClientToggleState;)V";
    /** JEI 15.26-15.59 and 19.42-19.54. */
    private static final String SORT_UPDATER_CONSTRUCTOR = "<init>(Lmezz/jei/gui/filter/IFilterTextSource;"
        + "Lmezz/jei/common/config/IClientConfig;Lmezz/jei/common/config/IIngredientFilterConfig;"
        + "Lmezz/jei/api/runtime/IIngredientManager;Ljava/util/function/Function;Ljava/util/List;"
        + "Lmezz/jei/api/helpers/IModIdHelper;Lmezz/jei/api/runtime/IIngredientVisibility;"
        + "Lmezz/jei/api/helpers/IColorHelper;Lmezz/jei/api/search/ISearchStorageBuilderFactory;"
        + "Lmezz/jei/common/config/IClientToggleState;)V";
    /** JEI 15.60-15.72, 19.55-19.67 and 29.38-29.50. */
    private static final String TYPE_SORTING_CONSTRUCTOR = "<init>(Lmezz/jei/gui/filter/IFilterTextSource;"
        + "Lmezz/jei/common/config/IClientConfig;Lmezz/jei/common/config/IIngredientFilterConfig;"
        + "Lmezz/jei/api/runtime/IIngredientManager;Ljava/util/function/Function;Ljava/util/List;"
        + "Lmezz/jei/api/helpers/IModIdHelper;Lmezz/jei/api/runtime/IIngredientVisibility;"
        + "Lmezz/jei/gui/config/IngredientTypeSortingConfig;Lmezz/jei/api/helpers/IColorHelper;"
        + "Lmezz/jei/api/search/ISearchStorageBuilderFactory;Lmezz/jei/common/config/IClientToggleState;)V";
    private static final String CREATE_ELEMENT_SEARCH = "Lmezz/jei/gui/ingredients/IngredientFilter;createElementSearch("
        + "Lmezz/jei/common/config/IClientConfig;Lmezz/jei/gui/search/ElementPrefixParser;"
        + "Ljava/util/List;Lmezz/jei/api/runtime/IIngredientManager;)Lmezz/jei/gui/search/IElementSearch;";

    @Shadow private IElementSearch elementSearch;
    @Shadow @Final private ElementPrefixParser elementPrefixParser;
    @Shadow @Final private IClientConfig clientConfig;
    @Shadow public abstract void invalidateCache();
    @Shadow public abstract void rebuildItemFilter();
    @Invoker("notifyListenersOfChange") protected abstract void jeiopt$notifyReady();

    /** JEI's own rule; newer builds also hide whole ingredient types. */
    @Invoker("updateHiddenState") protected abstract boolean jeiopt$updateHiddenState(IListElement<?> element);

    @WrapOperation(method = {COMPARATOR_CONSTRUCTOR, SORT_UPDATER_CONSTRUCTOR, TYPE_SORTING_CONSTRUCTOR},
        at = @At(value = "INVOKE", target = "Lmezz/jei/gui/ingredients/IngredientFilter;updateHiddenState("
            + "Lmezz/jei/gui/ingredients/IListElement;)Z"), require = 0)
    private boolean jeiopt$deferConstructorVisibility(IngredientFilter filter, IListElement<?> element,
        Operation<Boolean> original) {
        if (jeiopt$deferVisibility) {
            if (JeiOptBenchmark.ENABLED) {
                JeiOptBenchmark.visibilityDeferred();
            }
            return false;
        }
        return original.call(filter, element);
    }

    @Invoker("createElementSearch")
    private static IElementSearch jeiopt$createSearch(IClientConfig config, ElementPrefixParser parser,
        List<IListElementInfo<?>> infos, IIngredientManager manager) {
        throw new AssertionError("replaced by mixin");
    }

    // Not static: Mixin matches the handler's modifier against the enclosing constructor, not against the
    // redirected static call.
    @Redirect(method = {COMPARATOR_CONSTRUCTOR, SORT_UPDATER_CONSTRUCTOR, TYPE_SORTING_CONSTRUCTOR},
        at = @At(value = "INVOKE", target = CREATE_ELEMENT_SEARCH), require = 1)
    private IElementSearch jeiopt$deferSearch(IClientConfig config, ElementPrefixParser parser,
        List<IListElementInfo<?>> infos, IIngredientManager manager) {
        if (!JeiOptFilterBootstrap.canDeferFilter() || TooltipSearchAdapter.lowMemory(config)) {
            return jeiopt$createSearch(config, parser, infos, manager);
        }
        if (!JeiOptFilterBootstrap.canDeferTooltip() && !JeiOptFeatureFlags.tooltipSearchMetrics()) {
            var captured = DeferredNativeSearchStorage.capture(() -> jeiopt$createSearch(config, parser, List.of(), manager));
            jeiopt$pendingSearch = new JeiOptFilterBootstrap.Pending(infos, manager, captured.value(), captured.storages());
            jeiopt$deferVisibility = JeiOptCompatibilityState.isDeferredVisibilitySupported();
            return captured.value();
        }
        IElementSearch empty = jeiopt$createSearch(config, parser, List.of(), manager);
        jeiopt$pendingSearch = new JeiOptFilterBootstrap.Pending(infos, manager, empty, List.of());
        return empty;
    }

    @Inject(method = {COMPARATOR_CONSTRUCTOR, SORT_UPDATER_CONSTRUCTOR, TYPE_SORTING_CONSTRUCTOR},
        at = @At("RETURN"), require = 1)
    private void jeiopt$scheduleSearch(CallbackInfo callback) {
        JeiOptFilterBootstrap.Pending pending = jeiopt$pendingSearch;
        jeiopt$pendingSearch = null;
        jeiopt$deferVisibility = false;
        if (pending == null) { return; }
        JeiOptBenchmark.watchFilter(this, pending.ingredients());
        AsyncIngredientFilterBuilder.HiddenStateUpdater hiddenState = this::jeiopt$updateHiddenState;
        Runnable refresh = () -> { invalidateCache(); jeiopt$notifyReady(); };
        if (JeiOptFilterBootstrap.canDeferTooltip()) {
            JeiOptFilterBootstrap.scheduleTooltip(pending.ingredients(), pending.ingredientManager(),
                hiddenState, elementPrefixParser, pending.emptySearch(),
                () -> jeiopt$createSearch(clientConfig, elementPrefixParser, List.of(), pending.ingredientManager()),
                () -> jeiopt$createSearch(clientConfig, elementPrefixParser, pending.ingredients(), pending.ingredientManager()),
                search -> elementSearch = search, this::rebuildItemFilter, refresh);
        } else {
            JeiOptFilterBootstrap.scheduleNative(pending, hiddenState, elementPrefixParser,
                () -> jeiopt$createSearch(clientConfig, elementPrefixParser, pending.ingredients(), pending.ingredientManager()),
                search -> elementSearch = search, this::rebuildItemFilter, refresh);
        }
    }
}

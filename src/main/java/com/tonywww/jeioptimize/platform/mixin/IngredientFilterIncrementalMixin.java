package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.index.client.AsyncIngredientFilterBuilder;
import com.tonywww.jeioptimize.core.publication.client.JeiOptFilterBootstrap;
import com.tonywww.jeioptimize.dev.client.JeiOptBenchmark;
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

import java.util.ArrayList;
import java.util.List;

/**
 * Budgeted ingredient indexing for JEI 19.37-19.39, whose eleven-argument filter constructor still adds
 * ingredients one at a time. The constructor's own adds are collected instead, and client ticks add them to
 * the search JEI created before the filter is published.
 *
 * <p>The ingredient list is gathered from the redirected calls, so nothing here reads constructor arguments.
 * {@code JeiOptMixinPlugin} verifies the constructor, its single add loop and every member used here.
 */
@Pseudo
@Mixin(targets = "mezz.jei.gui.ingredients.IngredientFilter", remap = false)
public abstract class IngredientFilterIncrementalMixin {
    /** JEI 19.37. */
    private static final String COMPARATOR_CONSTRUCTOR = "<init>(Lmezz/jei/gui/filter/IFilterTextSource;"
        + "Lmezz/jei/common/config/IClientConfig;Lmezz/jei/common/config/IIngredientFilterConfig;"
        + "Lmezz/jei/api/runtime/IIngredientManager;Ljava/util/Comparator;Ljava/util/List;"
        + "Lmezz/jei/api/helpers/IModIdHelper;Lmezz/jei/api/runtime/IIngredientVisibility;"
        + "Lmezz/jei/api/helpers/IColorHelper;Lmezz/jei/api/search/ISearchStorageFactory;"
        + "Lmezz/jei/common/config/IClientToggleState;)V";
    /** JEI 19.38-19.39. */
    private static final String SORT_UPDATER_CONSTRUCTOR = "<init>(Lmezz/jei/gui/filter/IFilterTextSource;"
        + "Lmezz/jei/common/config/IClientConfig;Lmezz/jei/common/config/IIngredientFilterConfig;"
        + "Lmezz/jei/api/runtime/IIngredientManager;Ljava/util/function/Function;Ljava/util/List;"
        + "Lmezz/jei/api/helpers/IModIdHelper;Lmezz/jei/api/runtime/IIngredientVisibility;"
        + "Lmezz/jei/api/helpers/IColorHelper;Lmezz/jei/api/search/ISearchStorageFactory;"
        + "Lmezz/jei/common/config/IClientToggleState;)V";

    @Shadow private IElementSearch elementSearch;
    @Shadow @Final private ElementPrefixParser elementPrefixParser;
    @Shadow @Final private IClientConfig clientConfig;
    @Shadow @Final private IIngredientManager ingredientManager;
    @Shadow public abstract <V> void addIngredient(IListElementInfo<V> info);
    @Shadow public abstract void invalidateCache();
    @Shadow public abstract void rebuildItemFilter();
    @Invoker("notifyListenersOfChange") protected abstract void jeiopt$notifyReady();
    @Invoker("updateHiddenState") protected abstract boolean jeiopt$updateHiddenState(IListElement<?> element);

    @Invoker("createElementSearch")
    private static IElementSearch jeiopt$createSearch(IClientConfig config, ElementPrefixParser parser) {
        throw new AssertionError("replaced by mixin");
    }

    @Unique private boolean jeiopt$deferDecided;
    @Unique private List<IListElementInfo<?>> jeiopt$deferredInfos;

    @Redirect(method = {COMPARATOR_CONSTRUCTOR, SORT_UPDATER_CONSTRUCTOR}, at = @At(value = "INVOKE",
        target = "Lmezz/jei/gui/ingredients/IngredientFilter;addIngredient(Lmezz/jei/gui/ingredients/IListElementInfo;)V"),
        require = 1)
    private void jeiopt$collectIngredient(IngredientFilter filter, IListElementInfo<?> info) {
        if (!jeiopt$deferDecided) {
            jeiopt$deferDecided = true;
            if (JeiOptFilterBootstrap.canDeferFilter() && !TooltipSearchAdapter.lowMemory(clientConfig)) {
                jeiopt$deferredInfos = new ArrayList<>();
            }
        }
        if (jeiopt$deferredInfos != null) {
            jeiopt$deferredInfos.add(info);
        } else {
            addIngredient(info);
        }
    }

    @Inject(method = {COMPARATOR_CONSTRUCTOR, SORT_UPDATER_CONSTRUCTOR}, at = @At("RETURN"), require = 1)
    private void jeiopt$scheduleSearch(CallbackInfo callback) {
        List<IListElementInfo<?>> infos = jeiopt$deferredInfos;
        jeiopt$deferredInfos = null;
        if (infos == null) { return; }
        JeiOptBenchmark.watchFilter(this, infos);
        IElementSearch empty = elementSearch;
        IIngredientManager manager = ingredientManager;
        AsyncIngredientFilterBuilder.HiddenStateUpdater hiddenState = this::jeiopt$updateHiddenState;
        Runnable refresh = () -> { invalidateCache(); jeiopt$notifyReady(); };
        if (JeiOptFilterBootstrap.canDeferTooltip()) {
            JeiOptFilterBootstrap.scheduleTooltip(infos, manager, hiddenState, elementPrefixParser, empty,
                () -> jeiopt$createSearch(clientConfig, elementPrefixParser),
                () -> {
                    for (IListElementInfo<?> info : infos) {
                        hiddenState.update(info.getElement());
                        empty.add(info, manager);
                    }
                    return empty;
                },
                search -> elementSearch = search, this::rebuildItemFilter, refresh);
        } else {
            var pending = new JeiOptFilterBootstrap.Pending(infos, manager, empty, List.of());
            JeiOptFilterBootstrap.scheduleNative(pending, hiddenState, elementPrefixParser, () -> {
                IElementSearch fresh = jeiopt$createSearch(clientConfig, elementPrefixParser);
                for (IListElementInfo<?> info : infos) {
                    fresh.add(info, manager);
                }
                return fresh;
            }, search -> elementSearch = search, this::rebuildItemFilter, refresh);
        }
    }
}

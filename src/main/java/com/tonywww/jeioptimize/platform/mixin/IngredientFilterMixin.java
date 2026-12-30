package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.index.client.AsyncIngredientFilterBuilder;
import com.tonywww.jeioptimize.core.index.client.TooltipSearchShadow;
import com.tonywww.jeioptimize.core.publication.client.JeiOptFilterBootstrap;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.dev.client.JeiOptBenchmark;
import mezz.jei.api.helpers.IColorHelper;
import mezz.jei.api.helpers.IModIdHelper;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.api.runtime.IIngredientVisibility;
import mezz.jei.common.config.IClientConfig;
import mezz.jei.common.config.IClientToggleState;
import mezz.jei.common.config.IIngredientFilterConfig;
import mezz.jei.gui.filter.IFilterTextSource;
import mezz.jei.gui.ingredients.IListElement;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.ingredients.IngredientFilter;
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
        boolean deferred = JeiOptFilterBootstrap.canDeferFilter();
        if (this.clientConfig.isLowMemorySlowSearchEnabled()) {
            ModInfo.LOGGER.info("JEI Optimize retained JEI's low-memory ingredient search");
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
        } else if (deferred || JeiOptExecutors.isJeiStartThread() && JeiOptFeatureFlags.budgetedIngredientFilter()) {
            if (deferred) {
                JeiOptBenchmark.watchFilter(this, ingredients);
            }
            var pending = new JeiOptFilterBootstrap.Pending(ingredients, ingredientManager, elementSearch, List.of());
            JeiOptFilterBootstrap.scheduleNative(pending, AsyncIngredientFilterBuilder.visibilityRule(ingredientVisibility),
                elementPrefixParser, () -> {
                    IElementSearch fresh = new mezz.jei.gui.search.ElementSearch(elementPrefixParser);
                    fresh.addAll(ingredients, ingredientManager);
                    return fresh;
                }, search -> elementSearch = search, this::rebuildItemFilter,
                deferred ? () -> { invalidateCache(); jeiopt$notifyTooltipReady(); } : this::invalidateCache);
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

    private static void updateHiddenStateEquivalent(IListElement<?> element, IIngredientVisibility ingredientVisibility) {
        ITypedIngredient<?> typedIngredient = element.getTypedIngredient();
        boolean visible = ingredientVisibility.isIngredientVisible(typedIngredient);
        if (element.isVisible() != visible) {
            element.setVisible(visible);
        }
    }

}
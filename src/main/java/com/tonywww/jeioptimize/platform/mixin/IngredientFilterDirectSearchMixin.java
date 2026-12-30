package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import com.tonywww.jeioptimize.core.publication.client.JeiOptFilterBootstrap;
import com.tonywww.jeioptimize.dev.client.JeiOptBenchmark;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.gui.ingredients.IListElement;
import mezz.jei.gui.ingredients.IListElementInfo;
import mezz.jei.gui.ingredients.IngredientFilter;
import mezz.jei.gui.search.ElementPrefixParser;
import mezz.jei.gui.search.IElementSearch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Budgeted ingredient indexing for JEI builds whose filter constructor creates {@code ElementSearch}
 * directly (JEI 15.73+, 19.68+ and 29.51+, which use Lucene search storage).
 *
 * <p>During asynchronous GUI registration the search is constructed with no ingredients. The
 * constructor's RETURN callback then adds the ingredients on client ticks and flushes each storage's
 * queued index before publishing. Outside that window JEI builds the full search as usual.
 *
 * <p>The ingredient list is replaced as a call argument. Optimized JEI builds store the new search
 * object in a reused local slot before its constructor runs, so wrapping the instantiation itself is
 * not safe. The mixin plugin verifies the constructor, the single construction call and every member
 * used here before applying this mixin and {@code ElementSearchStorageAccessor}.
 */
@Pseudo
@Mixin(targets = "mezz.jei.gui.ingredients.IngredientFilter", remap = false)
public abstract class IngredientFilterDirectSearchMixin {
    private static final String CONSTRUCTOR = "<init>(Lmezz/jei/gui/filter/IFilterTextSource;"
        + "Lmezz/jei/common/config/IClientConfig;Lmezz/jei/common/config/IIngredientFilterConfig;"
        + "Lmezz/jei/api/runtime/IIngredientManager;Ljava/util/function/Function;Ljava/util/List;"
        + "Lmezz/jei/api/helpers/IModIdHelper;Lmezz/jei/api/runtime/IIngredientVisibility;"
        + "Lmezz/jei/gui/config/IngredientTypeSortingConfig;Lmezz/jei/api/helpers/IColorHelper;"
        + "Lmezz/jei/api/search/ISearchStorageBuilderFactory;Lmezz/jei/common/config/IClientToggleState;)V";

    @Shadow
    private IElementSearch elementSearch;

    @Unique
    private JeiOptFilterBootstrap.DirectPending jeiopt$directPending;

    @Shadow
    public abstract void invalidateCache();

    @Shadow
    public abstract void rebuildItemFilter();

    @Invoker("notifyListenersOfChange")
    protected abstract void jeiopt$notifyDirectSearchReady();

    @Invoker("updateHiddenState")
    protected abstract boolean jeiopt$updateDirectHiddenState(IListElement<?> element);

    @WrapOperation(method = CONSTRUCTOR,
        at = @At(value = "INVOKE", target = "Lmezz/jei/gui/ingredients/IngredientFilter;updateHiddenState("
            + "Lmezz/jei/gui/ingredients/IListElement;)Z"), require = 0)
    private boolean jeiopt$deferConstructorVisibility(IngredientFilter filter, IListElement<?> element,
        Operation<Boolean> original) {
        if (jeiopt$directPending != null && jeiopt$directPending.deferVisibility()) {
            if (JeiOptBenchmark.ENABLED) {
                JeiOptBenchmark.visibilityDeferred();
            }
            return false;
        }
        return original.call(filter, element);
    }

    @ModifyArg(
        method = CONSTRUCTOR,
        at = @At(value = "INVOKE", target = "Lmezz/jei/gui/search/ElementSearch;<init>("
            + "Lmezz/jei/gui/search/ElementPrefixParser;Ljava/util/Collection;Lmezz/jei/api/runtime/IIngredientManager;)V"),
        index = 1,
        require = 1
    )
    private Collection<IListElementInfo<?>> jeiopt$deferDirectSearch(
        ElementPrefixParser parser,
        Collection<IListElementInfo<?>> infos,
        IIngredientManager ingredientManager
    ) {
        if (!JeiOptFilterBootstrap.canDeferFilter()) {
            return infos;
        }
        jeiopt$directPending = new JeiOptFilterBootstrap.DirectPending(new ArrayList<>(infos), ingredientManager,
            parser, JeiOptCompatibilityState.isDeferredVisibilitySupported());
        return List.of();
    }

    @Inject(method = CONSTRUCTOR, at = @At("RETURN"), require = 1)
    private void jeiopt$scheduleDirectSearch(CallbackInfo callbackInfo) {
        JeiOptFilterBootstrap.DirectPending pending = jeiopt$directPending;
        jeiopt$directPending = null;
        if (pending == null) {
            return;
        }
        JeiOptBenchmark.watchFilter(this, pending.ingredients());
        JeiOptFilterBootstrap.scheduleDirect(
            pending,
            this.elementSearch,
            this::jeiopt$updateDirectHiddenState,
            search -> this.elementSearch = search,
            this::rebuildItemFilter,
            () -> {
                invalidateCache();
                jeiopt$notifyDirectSearchReady();
            }
        );
    }
}

package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.core.publication.client.InitialIngredientOrder;
import mezz.jei.gui.ingredients.IListElement;
import mezz.jei.gui.search.IElementSearch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Comparator;
import java.util.stream.Stream;

@Pseudo
@Mixin(targets = "mezz.jei.gui.ingredients.IngredientFilter", remap = false)
public abstract class InitialIngredientOrderMixin {
    @Shadow private IElementSearch elementSearch;

    @WrapOperation(method = "getIngredientListUncached(Ljava/lang/String;)Ljava/util/stream/Stream;",
        at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;sorted(Ljava/util/Comparator;)Ljava/util/stream/Stream;"),
        require = 0)
    private Stream<IListElement<?>> jeiOptimize$initialOrder(Stream<IListElement<?>> stream,
        Comparator<IListElement<?>> comparator, Operation<Stream<IListElement<?>>> original, String query) {
        var pending = query.isEmpty() ? InitialIngredientOrder.take(elementSearch) : null;
        if (pending == null) {
            return original.call(stream, comparator);
        }
        boolean parallel = stream.isParallel();
        var visible = stream.toList();
        var ordered = pending.apply(visible, comparator);
        if (ordered == null) {
            return original.call(parallel ? visible.parallelStream() : visible.stream(), comparator);
        }
        return parallel ? ordered.parallelStream() : ordered.stream();
    }
}

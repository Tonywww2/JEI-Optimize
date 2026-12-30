package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.platform.index.client.DeferredNativeSearchStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/**
 * Keeps the bulk builders of an empty search open while {@link IngredientFilterFactoryMixin} fills it, for
 * JEI builds that build storages in the {@code ElementSearch} constructor (15.24-15.65, 19.42-19.59, 29.43).
 * Outside that capture the builder is built as usual.
 */
@Pseudo
@Mixin(targets = "mezz.jei.gui.search.ElementSearch", remap = false)
public abstract class JeiNativeSearchCollectionBuilderMixin {
    @Coerce
    @WrapOperation(method = "<init>(Lmezz/jei/gui/search/ElementPrefixParser;Ljava/util/Collection;"
        + "Lmezz/jei/api/runtime/IIngredientManager;)V", at = @At(value = "INVOKE",
        target = "Lmezz/jei/api/search/ISearchStorageBuilder;build()Lmezz/jei/api/search/ISearchStorage;"), require = 1)
    private Object jeiopt$retainBulkBuilder(@Coerce Object builder, Operation<Object> original) {
        Object deferred = DeferredNativeSearchStorage.defer(builder);
        return deferred != null ? deferred : original.call(builder);
    }
}

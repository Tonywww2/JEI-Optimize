package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.platform.index.client.DeferredNativeSearchStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/**
 * The same bulk-builder deferral as {@link JeiNativeSearchCollectionBuilderMixin}, for JEI builds that moved
 * the build call into the static {@code createSearchable} helper (15.66-15.72, 19.60-19.67, 29.46-29.50).
 * Index rebuilds after startup run outside the capture and build as usual.
 */
@Pseudo
@Mixin(targets = "mezz.jei.gui.search.ElementSearch", remap = false)
public abstract class JeiNativeSearchableBuilderMixin {
    @Coerce
    @WrapOperation(method = "createSearchable(Lmezz/jei/common/search/PrefixInfo;Ljava/util/Collection;)"
        + "Lmezz/jei/common/search/PrefixedSearchable;", at = @At(value = "INVOKE",
        target = "Lmezz/jei/api/search/ISearchStorageBuilder;build()Lmezz/jei/api/search/ISearchStorage;"), require = 1)
    private static Object jeiopt$retainBulkBuilder(@Coerce Object builder, Operation<Object> original) {
        Object deferred = DeferredNativeSearchStorage.defer(builder);
        return deferred != null ? deferred : original.call(builder);
    }
}

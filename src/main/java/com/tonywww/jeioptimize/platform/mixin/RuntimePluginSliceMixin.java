package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.core.publication.client.RuntimePluginSlice;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Iterator;
import java.util.List;

@Pseudo
@Mixin(targets = "mezz.jei.library.load.PluginCaller", remap = false)
public abstract class RuntimePluginSliceMixin {
    @WrapOperation(
        method = "callOnPlugins(Ljava/lang/String;Ljava/util/List;Ljava/util/function/Consumer;)V",
        at = @At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;", ordinal = 0),
        require = 0
    )
    private static Iterator<?> jeiOptimize$runtimeIterator(List<?> list, Operation<Iterator<?>> original) {
        Iterator<?> iterator = original.call(list);
        return list instanceof RuntimePluginSlice<?> slice ? slice.limit(iterator) : iterator;
    }
}

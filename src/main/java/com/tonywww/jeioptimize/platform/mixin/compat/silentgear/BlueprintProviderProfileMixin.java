package com.tonywww.jeioptimize.platform.mixin.compat.silentgear;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.core.diagnostics.client.StageCosts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "net.silentchaos512.gear.crafting.ingredient.BlueprintIngredient", remap = false)
public abstract class BlueprintProviderProfileMixin {
    // The returned stream is lazy. Time the actual predicate during supplier expansion.
    @WrapOperation(method = "items()Ljava/util/stream/Stream;",
        at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;filter(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;"),
        require = 1, allow = 1)
    private <T> java.util.stream.Stream<T> jet$blueprints(java.util.stream.Stream<T> stream,
        java.util.function.Predicate<T> filter, Operation<java.util.stream.Stream<T>> original) {
        if (stream.isParallel()) return original.call(stream, filter);
        java.util.function.Predicate<T> observed = item -> {
            int token = StageCosts.start(StageCosts.Part.BLUEPRINT);
            boolean accepted = false;
            try {
                accepted = filter.test(item);
                return accepted;
            } finally {
                StageCosts.end(token, accepted ? 1 : 0);
            }
        };
        return original.call(stream, observed);
    }
}

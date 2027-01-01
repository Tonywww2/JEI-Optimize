package com.tonywww.jeioptimize.platform.mixin.compat.kubejs;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.platform.compat.kubejs.KubeJsHideIndex;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.runtime.IJeiRuntime;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import java.util.Iterator;
import java.util.function.Predicate;

@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.integration.forge.jei.HideJEIEventJS", remap = false)
public abstract class KubeJsHideItemsMixin {
    @Shadow @Final private IJeiRuntime runtime;
    @Shadow @Final private IIngredientType<?> type;
    @Unique private KubeJsHideIndex jet$hideIndex;
    @Unique private boolean jet$hideClosed;
    @Unique private long jet$removalStarted;

    @WrapOperation(
        method = "hide(Ljava/lang/Object;)V",
        at = @At(value = "INVOKE", target = "Ljava/util/Collection;iterator()Ljava/util/Iterator;"),
        require = 1, allow = 1
    )
    private Iterator<?> jet$candidates(Collection<?> entries, Operation<Iterator<?>> original,
                                       @Local(index = 2) Predicate<?> predicate) {
        Iterator<?> source = original.call(entries);
        if (jet$hideClosed || type != VanillaTypes.ITEM_STACK || !JeiOptFeatureFlags.enabled()) {
            return source;
        }
        if (jet$hideIndex == null) {
            jet$hideIndex = new KubeJsHideIndex();
        }
        return jet$hideIndex.select(runtime, entries, source, predicate);
    }

    @Inject(method = "getAllIngredients()Ljava/util/Collection;", at = @At("HEAD"), require = 1)
    private void jet$exposed(CallbackInfoReturnable<Collection<?>> cir) {
        // A script retaining the live stacks could change their keys between two hide calls.
        jet$closeIndex();
    }

    @Inject(method = "afterPosted(Ldev/latvian/mods/kubejs/event/EventResult;)V", at = @At("HEAD"), require = 1)
    private void jet$finish(CallbackInfo ci) {
        jet$closeIndex();
        if (type == VanillaTypes.ITEM_STACK) {
            jet$removalStarted = KubeJsHideIndex.beginRemoval();
        }
    }

    @Inject(method = "afterPosted(Ldev/latvian/mods/kubejs/event/EventResult;)V", at = @At("RETURN"), require = 1)
    private void jet$removed(CallbackInfo ci) {
        KubeJsHideIndex.endRemoval(jet$removalStarted);
    }

    @Unique
    private void jet$closeIndex() {
        jet$hideClosed = true;
        if (jet$hideIndex != null) {
            jet$hideIndex.finish();
            jet$hideIndex = null;
        }
    }
}

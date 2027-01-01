package com.tonywww.jeioptimize.platform.mixin.compat.kubejs;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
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

import java.util.Iterator;
import java.util.List;
import java.util.function.Predicate;

/** Both removeEntries events own separate snapshots and apply their own hidden sets after posting. */
@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.integration.jei.JEIRemoveEntriesKubeEvent", remap = false)
public abstract class KubeJsRemoveEntriesMixin {
    @Shadow @Final private IJeiRuntime runtime;
    @Shadow @Final private IIngredientType<?> ingredientType;
    @Unique private KubeJsHideIndex jet$removeIndex;
    @Unique private boolean jet$removeClosed;
    @Unique private long jet$removalStarted;

    @WrapOperation(
        method = "remove(Ldev/latvian/mods/rhino/Context;Ljava/lang/Object;)V",
        at = @At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;"),
        require = 1, allow = 1
    )
    private Iterator<?> jet$removeCandidates(List<?> entries, Operation<Iterator<?>> original,
                                             @Local(index = 3) Predicate<?> predicate,
                                             @Share("jetItemScan") LocalRef<StartupProfile.Phase> sample) {
        Iterator<?> source = original.call(entries);
        if (jet$removeClosed || ingredientType != VanillaTypes.ITEM_STACK || !JeiOptFeatureFlags.enabled()) {
            return source;
        }
        if (jet$removeIndex == null) {
            jet$removeIndex = new KubeJsHideIndex();
        }
        Iterator<?> selected = jet$removeIndex.select(runtime, entries, source, predicate);
        if (selected == source && StartupProfile.active()) {
            var phase = StartupProfile.phase("kubejs-item-scan");
            if (phase != null) {
                phase.detail = predicate == null ? "null" : predicate.getClass().getName();
                sample.set(phase);
            }
        }
        return selected;
    }

    @Inject(method = "remove(Ldev/latvian/mods/rhino/Context;Ljava/lang/Object;)V", at = @At("RETURN"), require = 0)
    private void jet$endItemScan(CallbackInfo ci, @Share("jetItemScan") LocalRef<StartupProfile.Phase> sample) {
        if (sample.get() != null) sample.get().close();
    }

    @Inject(method = "afterPosted(Ldev/latvian/mods/kubejs/event/EventResult;)V", at = @At("HEAD"), require = 1)
    private void jet$finishRemove(CallbackInfo ci) {
        jet$removeClosed = true;
        if (jet$removeIndex != null) {
            jet$removeIndex.finish();
            jet$removeIndex = null;
        }
        if (ingredientType == VanillaTypes.ITEM_STACK) {
            jet$removalStarted = KubeJsHideIndex.beginRemoval();
        }
    }

    @Inject(method = "afterPosted(Ldev/latvian/mods/kubejs/event/EventResult;)V", at = @At("RETURN"), require = 1)
    private void jet$removed(CallbackInfo ci) {
        KubeJsHideIndex.endRemoval(jet$removalStarted);
    }
}

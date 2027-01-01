package com.tonywww.jeioptimize.platform.mixin.compat.kubejs;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Includes wrapping the predicate, narrowing the candidates and the original scan. */
@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.integration.jei.JEIRemoveEntriesKubeEvent", remap = false)
public abstract class KubeJsRemoveEntriesProfileMixin {
    @Inject(method = "remove(Ldev/latvian/mods/rhino/Context;Ljava/lang/Object;)V", at = @At("HEAD"))
    private void jet$removeStart(CallbackInfo ci, @Share("jetRemove") LocalRef<StartupProfile.Phase> sample) {
        sample.set(StartupProfile.phase("kubejs-remove-entries"));
    }

    @Inject(method = "remove(Ldev/latvian/mods/rhino/Context;Ljava/lang/Object;)V", at = @At("RETURN"))
    private void jet$removeEnd(CallbackInfo ci, @Share("jetRemove") LocalRef<StartupProfile.Phase> sample) {
        if (sample.get() != null) sample.get().close();
    }
}

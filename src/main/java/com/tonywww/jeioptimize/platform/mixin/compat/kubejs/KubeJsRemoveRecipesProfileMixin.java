package com.tonywww.jeioptimize.platform.mixin.compat.kubejs;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Per-invocation only. Exceptions propagate untouched and discard incomplete samples. */
@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.integration.jei.JEIRemoveRecipesKubeEvent", remap = false)
public abstract class KubeJsRemoveRecipesProfileMixin {
    @Inject(method = "afterPosted(Ldev/latvian/mods/kubejs/event/EventResult;)V", at = @At("HEAD"), require = 0)
    private void jet$beginRecipeRemoval(CallbackInfo ci, @Share("jetRecipeRemoval") LocalRef<StartupProfile.Phase> sample) {
        if (StartupProfile.active()) {
            sample.set(StartupProfile.phase("kubejs-remove-recipes"));
        }
    }

    @Inject(method = "afterPosted(Ldev/latvian/mods/kubejs/event/EventResult;)V", at = @At("RETURN"), require = 0)
    private void jet$endRecipeRemoval(CallbackInfo ci, @Share("jetRecipeRemoval") LocalRef<StartupProfile.Phase> sample) {
        if (sample.get() != null) sample.get().close();
    }
}

package com.tonywww.jeioptimize.platform.mixin.compat.kubejs;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.platform.diagnostics.client.JeiPluginCallContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Only cache misses perform a registry scan. Leave the filter and its lambda identity untouched. */
@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.holder.RegExHolderSet", remap = false)
public abstract class KubeJsRegexProfileMixin {
    @Inject(method = "contents()Ljava/util/List;", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/core/HolderLookup$RegistryLookup;listElements()Ljava/util/stream/Stream;"),
        require = 1, allow = 1)
    private void jet$start(CallbackInfoReturnable<List<?>> ci, @Share("jetScan") LocalRef<StartupProfile.Phase> sample) {
        var context = JeiPluginCallContext.currentCall().orElse(null);
        if (context != null && "Sending Runtime".equals(context.phase())
            && "dev.latvian.mods.kubejs.integration.jei.KubeJSJEIPlugin".equals(context.pluginClass())) {
            sample.set(StartupProfile.phase("kubejs-regex-scan"));
        }
    }

    @Inject(method = "contents()Ljava/util/List;", at = @At("RETURN"), require = 1, allow = 1)
    private void jet$end(CallbackInfoReturnable<List<?>> ci, @Share("jetScan") LocalRef<StartupProfile.Phase> sample) {
        var phase = sample.get();
        if (phase != null) {
            phase.count = ci.getReturnValue().size();
            phase.detail = "matched=" + phase.count;
            phase.close();
        }
    }
}

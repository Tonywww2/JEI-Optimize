package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import com.tonywww.jeioptimize.platform.index.client.SharedTextProxy;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** {@link TooltipTextStorageMixin} for JEI builds that create storages through builders. Only pinyin trees are shared here. */
@Pseudo
@Mixin(targets = "mezz.jei.common.search.PrefixInfo", remap = false)
public abstract class TooltipTextBuilderMixin {
    @Shadow @Final private char prefix;

    @Inject(method = "createStorageBuilder", at = @At("RETURN"), cancellable = true)
    private void jeiOptimize$shareTexts(CallbackInfoReturnable<Object> callback) {
        if (prefix != 0 && prefix == JeiOptCompatibilityState.sharedTextPrefix()) {
            callback.setReturnValue(SharedTextProxy.share(callback.getReturnValue()));
        }
    }
}

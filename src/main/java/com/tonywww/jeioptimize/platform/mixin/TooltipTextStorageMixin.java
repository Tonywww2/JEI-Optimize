package com.tonywww.jeioptimize.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
//? if <26.1 {
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.platform.index.client.SharedTextStorage;
import mezz.jei.core.search.ISearchStorage;
import mezz.jei.core.search.suffixtree.GeneralizedSuffixTree;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//?}

/**
 * Stores equal tooltip texts once. JEI writes this tree on the client thread. Trees of other mods are left alone.
 * With tooltipSearchIndex on, the background index shares the texts itself and expects JEI's own empty tree here.
 */
@Pseudo
@Mixin(targets = "mezz.jei.core.search.PrefixInfo", remap = false)
public abstract class TooltipTextStorageMixin {
    //? if <26.1 {
    @Shadow @Final private char prefix;

    @Inject(method = "createStorage", at = @At("RETURN"), cancellable = true)
    private void jeiOptimize$shareTexts(CallbackInfoReturnable<ISearchStorage<?>> callback) {
        if (prefix != 0 && prefix == JeiOptCompatibilityState.sharedTextPrefix() && !JeiOptFeatureFlags.tooltipSearchIndex()
            && callback.getReturnValue().getClass() == GeneralizedSuffixTree.class) {
            callback.setReturnValue(new SharedTextStorage<>());
        }
    }
    //?}
}

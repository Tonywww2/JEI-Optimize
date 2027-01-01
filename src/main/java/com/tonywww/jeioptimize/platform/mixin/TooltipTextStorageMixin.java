package com.tonywww.jeioptimize.platform.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
//? if <26.1 {
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.platform.index.client.OverlappedSearchText;
import com.tonywww.jeioptimize.platform.index.client.SharedTextStorage;
import com.tonywww.jeioptimize.platform.index.client.SharedTexts;
import mezz.jei.core.search.ISearchStorage;
import mezz.jei.core.search.suffixtree.GeneralizedSuffixTree;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
//?}

/**
 * Stores equal tooltip texts once. JEI writes this storage on the client thread. Unknown storages are left alone.
 * With tooltipSearchIndex on, the background index shares the texts itself and expects JEI's own empty tree here.
 * It is not used with a pinyin tree.
 */
@Pseudo
@Mixin(targets = "mezz.jei.core.search.PrefixInfo", remap = false)
public abstract class TooltipTextStorageMixin {
    //? if <26.1 {
    @Shadow @Final private char prefix;

    @Inject(method = "createStorage", at = @At("RETURN"), cancellable = true)
    private void jeiOptimize$shareTexts(CallbackInfoReturnable<ISearchStorage<?>> callback) {
        ISearchStorage<?> storage = callback.getReturnValue();
        if (prefix == 0 && storage.getClass() == GeneralizedSuffixTree.class) {
            Object names = OverlappedSearchText.claimNameStorage();
            if (names instanceof ISearchStorage<?> prepared) {
                callback.setReturnValue(prepared);
            }
            return;
        }
        if (prefix != 0 && prefix == JeiOptCompatibilityState.sharedTextPrefix() && SharedTexts.supports(storage)
            && !(JeiOptFeatureFlags.tooltipSearchIndex() && storage.getClass() == GeneralizedSuffixTree.class)) {
            callback.setReturnValue(new SharedTextStorage<>(storage));
        }
    }
    //?}
}

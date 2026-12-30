package com.tonywww.jeioptimize.platform.mixin.compat.irons;

import com.tonywww.jeioptimize.compat.irons.IronsSpellsRecipeCompactor;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Pseudo
@Mixin(targets = "io.redspace.ironsspellbooks.jei.ArcaneAnvilRecipeMaker", remap = false)
public abstract class IronsSpellsArcaneAnvilMakerMixin {
    @Inject(method = "getRecipes(Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;Lio/redspace/ironsspellbooks/jei/JeiPlugin$ItemFinder;)Ljava/util/List;",
        at = @At("RETURN"), cancellable = true)
    private static void jeiOptimize$compactImbuingRecipes(CallbackInfoReturnable<List<?>> callbackInfo) {
        if (JeiOptFeatureFlags.compactIronsSpellsImbuing() && callbackInfo.getReturnValue() != null) {
            callbackInfo.setReturnValue(IronsSpellsRecipeCompactor.compact(callbackInfo.getReturnValue()));
        }
    }
}
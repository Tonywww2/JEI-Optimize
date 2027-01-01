package com.tonywww.jeioptimize.platform.mixin.compat.gtceu;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.injection.Coerce;
import com.tonywww.jeioptimize.core.diagnostics.client.StageCosts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.lowdragmc.lowdraglib.jei.ModularUIRecipeCategory", remap = false)
public abstract class GtceuProviderProfileMixin {
    @Inject(method = "getModularWrapper(Ljava/lang/Object;)Lcom/lowdragmc/lowdraglib/jei/ModularWrapper;", at = @At("HEAD"), require = 0, remap = false)
    private void jet$gt_wrapperStart(CallbackInfoReturnable<?> ci, @Share("jetGT_WRAPPER") LocalIntRef token) {
        token.set(getClass().getName().equals("com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeJEICategory")
            ? StageCosts.start(StageCosts.Part.GT_WRAPPER) : -1);
    }

    @Inject(method = "getModularWrapper(Ljava/lang/Object;)Lcom/lowdragmc/lowdraglib/jei/ModularWrapper;", at = @At("RETURN"), require = 0, remap = false)
    private void jet$gt_wrapperEnd(CallbackInfoReturnable<?> ci, @Share("jetGT_WRAPPER") LocalIntRef token) {
        StageCosts.end(token.get());
    }

    @WrapOperation(method = "setRecipe(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;Ljava/lang/Object;Lmezz/jei/api/recipe/IFocusGroup;)V",
        at = @At(value = "INVOKE", target = "Lcom/lowdragmc/lowdraglib/jei/ModularWrapper;setRecipeWidget(II)V"),
        require = 0)
    private void jet$widgets(@Coerce Object wrapper, int x, int y, Operation<Void> original) {
        int token = getClass().getName().equals("com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeJEICategory")
            ? StageCosts.start(StageCosts.Part.GT_WIDGETS) : -1;
        try {
            original.call(wrapper, x, y);
        } finally {
            StageCosts.end(token);
        }
    }
}

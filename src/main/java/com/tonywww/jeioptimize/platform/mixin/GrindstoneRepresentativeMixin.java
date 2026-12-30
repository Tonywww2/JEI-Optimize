package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.recipe.JeiRecipeGenerationLimiter;
import mezz.jei.api.runtime.IIngredientManager;
import mezz.jei.common.platform.IPlatformRecipeHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.stream.Stream;

@Pseudo
@Mixin(targets = "mezz.jei.library.plugins.vanilla.grindstone.GrindstoneRecipeMaker", remap = false)
public abstract class GrindstoneRepresentativeMixin {
    @Inject(
        method = "getGrindstoneRecipes(Lmezz/jei/api/runtime/IIngredientManager;Lmezz/jei/common/platform/IPlatformRecipeHelper;)Ljava/util/List;",
        at = @At("HEAD"),
        require = 1
    )
    private static void jeiOptimize$beginRepresentativeSelection(
        IIngredientManager ingredientManager,
        IPlatformRecipeHelper platformHelper,
        CallbackInfoReturnable<List<?>> callbackInfo
    ) {
        if (JeiOptFeatureFlags.optimizeGrindstoneRepresentatives()) {
            JeiRecipeGenerationLimiter.beginGrindstone(
                ingredientManager,
                JeiOptFeatureFlags.grindstoneRepresentativesPerEnchantment()
            );
        } else {
            JeiRecipeGenerationLimiter.clearGrindstone();
        }
    }

    @Inject(
        //? if forge || >=26.1 {
        method = "getRepairRecipes(Lmezz/jei/common/platform/IPlatformRecipeHelper;Lmezz/jei/api/runtime/IIngredientManager;Lnet/minecraft/world/inventory/GrindstoneMenu;)Ljava/util/stream/Stream;",
        //?} else {
        /*// JEI 19.27, and JEI 19.36+ which adds the grindstone menu.
        method = {
            "getRepairRecipes(Lmezz/jei/common/platform/IPlatformRecipeHelper;Lmezz/jei/api/runtime/IIngredientManager;)Ljava/util/stream/Stream;",
            "getRepairRecipes(Lmezz/jei/common/platform/IPlatformRecipeHelper;Lmezz/jei/api/runtime/IIngredientManager;Lnet/minecraft/world/inventory/GrindstoneMenu;)Ljava/util/stream/Stream;"
        },
        *///?}
        at = @At("RETURN"),
        cancellable = true,
        require = 1
    )
    private static void jeiOptimize$limitRepairExamples(
        CallbackInfoReturnable<Stream<?>> callbackInfo
    ) {
        if (JeiOptFeatureFlags.optimizeGrindstoneRepresentatives() && callbackInfo.getReturnValue() != null) {
            callbackInfo.setReturnValue(
                callbackInfo.getReturnValue().limit(JeiOptFeatureFlags.grindstoneRepairRepresentatives())
            );
        }
    }

    @Inject(
        method = "getGrindstoneRecipes(Lmezz/jei/api/runtime/IIngredientManager;Lmezz/jei/common/platform/IPlatformRecipeHelper;)Ljava/util/List;",
        at = @At("RETURN"),
        require = 1
    )
    private static void jeiOptimize$endRepresentativeSelection(
        CallbackInfoReturnable<List<?>> callbackInfo
    ) {
        JeiRecipeGenerationLimiter.endGrindstone();
    }

}

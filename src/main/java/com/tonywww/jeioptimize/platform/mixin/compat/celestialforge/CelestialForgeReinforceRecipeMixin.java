package com.tonywww.jeioptimize.platform.mixin.compat.celestialforge;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.compat.celestialforge.CelestialForgeReinforceCache;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.recipe.ItemStackRepresentativeSelector;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.recipe.RecipeIngredientAccess;
import net.minecraft.world.item.crafting.Ingredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.xiaoyue.celestial_forge.compat.ReinforceRecipeWrapper", remap = false)
public abstract class CelestialForgeReinforceRecipeMixin {
    @Inject(method = "input", at = @At("HEAD"), cancellable = true)
    private void jeiOptimize$useCachedInput(CallbackInfoReturnable<Ingredient> callbackInfo,
        @Share("inputScope") LocalRef<CelestialForgeReinforceCache> captured) {
        boolean aggressive = JeiOptFeatureFlags.aggressiveCelestialForgeReinforce();
        if (!JeiOptFeatureFlags.cacheCelestialForgeReinforce() && !aggressive) {
            return;
        }
        var scope = CelestialForgeReinforceCache.capture(JeiOptExecutors.currentJeiStartGeneration());
        if (scope == null) {
            return;
        }
        captured.set(scope);
        Ingredient cached = scope.getInput(this, aggressive, JeiOptFeatureFlags.aggressiveRepresentativesPerGroup());
        if (cached != null) {
            callbackInfo.setReturnValue(cached);
        }
    }

    @Inject(method = "input", at = @At("RETURN"), cancellable = true)
    private void jeiOptimize$cacheInput(CallbackInfoReturnable<Ingredient> callbackInfo,
        @Share("inputScope") LocalRef<CelestialForgeReinforceCache> captured) {
        Ingredient input = callbackInfo.getReturnValue();
        boolean aggressive = JeiOptFeatureFlags.aggressiveCelestialForgeReinforce();
        if (captured.get() != null && JeiOptFeatureFlags.cacheCelestialForgeReinforce() && !aggressive) {
            captured.get().putInput(this, input);
        }
        if (aggressive && input != null && RecipeIngredientAccess.canFlatten(input)) {
            input = RecipeIngredientAccess.ofStacks(ItemStackRepresentativeSelector.selectFamilies(
                java.util.Arrays.asList(RecipeIngredientAccess.items(input)),
                JeiOptFeatureFlags.aggressiveRepresentativesPerGroup()
            ).stream());
            callbackInfo.setReturnValue(input);
        }
    }

    @Inject(method = "result", at = @At("HEAD"), cancellable = true)
    private void jeiOptimize$useCachedResult(CallbackInfoReturnable<Ingredient> callbackInfo,
        @Share("resultScope") LocalRef<CelestialForgeReinforceCache> captured) {
        if (!JeiOptFeatureFlags.cacheCelestialForgeReinforce()
            || JeiOptFeatureFlags.aggressiveCelestialForgeReinforce()) {
            return;
        }
        var scope = CelestialForgeReinforceCache.capture(JeiOptExecutors.currentJeiStartGeneration());
        if (scope == null) {
            return;
        }
        captured.set(scope);
        Ingredient cached = scope.getResult(this);
        if (cached != null) {
            callbackInfo.setReturnValue(cached);
        }
    }

    @Inject(method = "result", at = @At("RETURN"))
    private void jeiOptimize$cacheResult(CallbackInfoReturnable<Ingredient> callbackInfo,
        @Share("resultScope") LocalRef<CelestialForgeReinforceCache> captured) {
        if (captured.get() != null && JeiOptFeatureFlags.cacheCelestialForgeReinforce()
            && !JeiOptFeatureFlags.aggressiveCelestialForgeReinforce()) {
            captured.get().putResult(this, callbackInfo.getReturnValue());
        }
    }
}

package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.platform.jei.selection.RecipeTraceContract;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** One existing method, split between verified call boundaries. The held phase belongs to this invocation. */
@Pseudo
@Mixin(targets = "mezz.jei.library.plugins.vanilla.VanillaPlugin", remap = false)
public abstract class VanillaCategoryProfileMixin {
    @Inject(method = RecipeTraceContract.REGISTER, at = @At("HEAD"), require = 1, allow = 1)
    private void jet$client(CallbackInfo ci, @Share("jetVanilla") LocalRef<StartupProfile.Phase> scope) {
        scope.set(StartupProfile.phase("vanilla-client"));
    }

    @Inject(method = RecipeTraceContract.REGISTER, at = @At(value = "INVOKE", target = RecipeTraceContract.FUEL), require = 1, allow = 1)
    private void jet$fuel(CallbackInfo ci, @Share("jetVanilla") LocalRef<StartupProfile.Phase> scope) {
        if (scope.get() != null) scope.get().close();
        scope.set(StartupProfile.phase("vanilla-fuel"));
    }

    @Inject(method = RecipeTraceContract.REGISTER, at = @At(value = "INVOKE", target = RecipeTraceContract.COLLECT, shift = At.Shift.AFTER), require = 1, allow = 1)
    private void jet$construction(CallbackInfo ci, @Share("jetVanilla") LocalRef<StartupProfile.Phase> scope) {
        if (scope.get() != null) scope.get().close();
        scope.set(StartupProfile.phase("vanilla-construction"));
    }

    @Inject(method = RecipeTraceContract.REGISTER, at = @At(value = "INVOKE", target = RecipeTraceContract.CATEGORIES), require = 1, allow = 1)
    private void jet$registration(CallbackInfo ci, @Share("jetVanilla") LocalRef<StartupProfile.Phase> scope) {
        if (scope.get() != null) scope.get().close();
        scope.set(StartupProfile.phase("vanilla-registration"));
    }

    @Inject(method = RecipeTraceContract.REGISTER, at = @At("RETURN"), require = 1, allow = 1)
    private void jet$end(CallbackInfo ci, @Share("jetVanilla") LocalRef<StartupProfile.Phase> scope) {
        if (scope.get() != null) scope.get().close();
        scope.set(null);
    }
}

package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.jei.client.JeiOptStartupDriver;
import mezz.jei.library.startup.JeiStarter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Runs JEI's plugin startup on a background thread so the render thread never blocks on it.
 *
 * <p>Each startup has a generation token. Stopping the world cancels the token, interrupts the
 * dedicated startup thread, and prevents a stale runtime from being published.
 */
@Pseudo
@Mixin(targets = "mezz.jei.library.startup.JeiStarter", remap = false)
public abstract class JeiStarterMixin {
    @Inject(method = "start()V", at = @At("HEAD"), cancellable = true)
    private void jeiOptimize$startJeiOnBackgroundThread(CallbackInfo ci) {
        if (StartupProfile.ENABLED && !JeiOptExecutors.isJeiStartThread()) {
            StartupProfile.start();
        }
        if (JeiOptStartupDriver.startAsyncIfSupported(() -> ((JeiStarter) (Object) this).start())) {
            ci.cancel();
        }
    }

    @Inject(method = "stop()V", at = @At("HEAD"))
    private void jeiOptimize$cancelJeiStartup(CallbackInfo ci) {
        JeiOptStartupDriver.onJeiStopping();
    }

    @Inject(method = "start()V", at = @At("RETURN"))
    private void jeiOptimize$finishMemoryDiagnostics(CallbackInfo ci) {
        JeiOptStartupDriver.onJeiStarted();
    }
}

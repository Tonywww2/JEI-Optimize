package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.diagnostics.client.JeiOptStartupDiagnostics;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.dev.client.JeiOptBenchmark;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class ClientTickHookMixin {
    @Unique
    private long jeiOptimize$tickStarted;

    @Inject(method = "tick", at = @At("HEAD"))
    private void jeiOptimize$startTickTiming(CallbackInfo callbackInfo) {
        jeiOptimize$tickStarted = JeiOptBenchmark.ENABLED || JeiOptStartupDiagnostics.isTimingStartup()
            ? System.nanoTime() : 0L;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void jeiOptimize$drainClientTickQueue(CallbackInfo callbackInfo) {
        JeiOptClientTickQueue.drainForCurrentTick();
        JeiOptStartupDiagnostics.clientTickFinished(jeiOptimize$tickStarted);
        JeiOptBenchmark.tick(jeiOptimize$tickStarted);
    }

    @Inject(method = "runTick", at = @At("HEAD"))
    private void jeiOptimize$measureFrame(boolean renderLevel, CallbackInfo callbackInfo) {
        if (JeiOptClientTickQueue.beginFrame(renderLevel)) {
            JeiOptBenchmark.frame();
        }
    }

    @Inject(method = "runTick", at = @At("RETURN"))
    private void jeiOptimize$leaveFrame(boolean renderLevel, CallbackInfo ci) {
        JeiOptClientTickQueue.leaveFrame();
    }

    //? if >=26.1 {
    /*// renderFrame(false) can also be entered directly, e.g. during a nested loading screen.
    @Inject(method = "renderFrame(Z)V", at = @At("HEAD"), require = 0)
    private void jeiOptimize$guardRenderOnlyFrame(boolean advanceGameTime, CallbackInfo ci) {
        if (!advanceGameTime) {
            JeiOptClientTickQueue.renderOnly();
        }
    }

    @ModifyArg(method = "renderFrame(Z)V", at = @At(value = "INVOKE", remap = false,
        target = "Lnet/minecraft/client/FramerateLimiter;limitDisplayFPS(I)V"
    *///?} else {
    @ModifyArg(method = "runTick", at = @At(value = "INVOKE", remap = false,
        target = "Lcom/mojang/blaze3d/systems/RenderSystem;limitDisplayFPS(I)V"
    //?}
    ), index = 0, require = 0)
    private int jeiOptimize$beforeLimit(int fps) {
        JeiOptClientTickQueue.endFrame(fps);
        return fps;
    }
}

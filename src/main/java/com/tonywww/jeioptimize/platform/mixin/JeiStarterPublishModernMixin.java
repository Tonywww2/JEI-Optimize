package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.publication.client.JeiOptRuntimePublication;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.common.Internal;
import mezz.jei.library.startup.JeiStarter;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Pseudo
@Mixin(targets = "mezz.jei.library.startup.JeiStarter", remap = false)
public abstract class JeiStarterPublishModernMixin {
    @Shadow(remap = false)
    private boolean running;

    @Redirect(
        method = "start()V",
        at = @At(
            value = "INVOKE",
            target = "Lmezz/jei/common/Internal;setRuntime(Lmezz/jei/api/runtime/IJeiRuntime;)V"
        )
    )
    private void jeiOptimize$captureRuntime(IJeiRuntime runtime) {
        if (!JeiOptExecutors.isJeiStartThread()) {
            Internal.setRuntime(runtime);
            return;
        }
        JeiOptRuntimePublication.deferInstallation(() -> {
            Internal.setRuntime(runtime);
            running = true;
        });
    }

    @Redirect(
        method = "start()V",
        at = @At(
            value = "FIELD",
            target = "Lmezz/jei/library/startup/JeiStarter;running:Z",
            opcode = Opcodes.PUTFIELD
        )
    )
    private void jeiOptimize$publishRuntimeAndMarkRunning(JeiStarter instance, boolean value) {
        if (!value || !JeiOptExecutors.isJeiStartThread()) {
            running = value;
            return;
        }

        JeiOptRuntimePublication.publishDeferredInstallation();
    }

}
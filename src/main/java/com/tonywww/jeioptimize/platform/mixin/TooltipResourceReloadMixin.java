package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.platform.jei.client.JeiOptStartupDriver;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "mezz.jei.gui.startup.ResourceReloadHandler", remap = false)
public abstract class TooltipResourceReloadMixin {
    @Inject(method = {
        "onResourceManagerReload(Lnet/minecraft/server/packs/resources/ResourceManager;)V",
        "m_6213_(Lnet/minecraft/server/packs/resources/ResourceManager;)V"
    }, at = @At("HEAD"))
    private void jeiopt$recordResourceReload(CallbackInfo callback) {
        // JEI can rebuild its info cache from a partially filled search in any deferred mode.
        JeiOptStartupDriver.onResourceReload();
    }
}
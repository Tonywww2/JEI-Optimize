package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.dev.client.JeiOptBenchmark;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "mezz.jei.gui.overlay.IngredientListOverlay", remap = false)
public abstract class TooltipBenchmarkOverlayMixin {
    // Forge calls drawScreen, while modern NeoForge dispatches drawForeground directly.
    @Inject(method = {
        "drawScreen(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/gui/GuiGraphics;IIF)V",
        "drawForeground(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/gui/GuiGraphics;IIF)V"
    }, at = @At("RETURN"), require = 1)
    private void jeiopt$recordSidebar(CallbackInfo callback) {
        JeiOptBenchmark.sidebarDrawn();
    }
}

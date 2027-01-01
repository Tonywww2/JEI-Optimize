package com.tonywww.jeioptimize.platform.mixin.compat.minecolonies;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.tonywww.jeioptimize.core.diagnostics.client.StageCosts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.minecolonies.core.compatibility.jei.JobBasedRecipeCategory", remap = false)
public abstract class MineToolProviderProfileMixin {
    @Inject(method = "addToolSlot(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;Lcom/minecolonies/api/equipment/registry/EquipmentTypeEntry;IIZ)V", at = @At("HEAD"), require = 0, remap = false)
    private void jet$tool_slotStart(CallbackInfo ci, @Share("jetTOOL_SLOT") LocalIntRef token) {
        token.set(StageCosts.start(StageCosts.Part.TOOL_SLOT));
    }

    @Inject(method = "addToolSlot(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;Lcom/minecolonies/api/equipment/registry/EquipmentTypeEntry;IIZ)V", at = @At("RETURN"), require = 0, remap = false)
    private void jet$tool_slotEnd(CallbackInfo ci, @Share("jetTOOL_SLOT") LocalIntRef token) {
        StageCosts.end(token.get());
    }
}

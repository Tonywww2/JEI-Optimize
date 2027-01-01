package com.tonywww.jeioptimize.platform.mixin.compat.minecolonies;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.tonywww.jeioptimize.core.diagnostics.client.StageCosts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.minecolonies.api.equipment.registry.EquipmentTypeEntry", remap = false)
public abstract class MineEquipmentProviderProfileMixin {
    @Inject(method = "checkIsEquipment(Lnet/minecraft/world/item/ItemStack;)Z", at = @At("HEAD"), require = 0, remap = false)
    private void jet$equipmentStart(CallbackInfoReturnable<?> ci, @Share("jetEQUIPMENT") LocalIntRef token) {
        token.set(StageCosts.start(StageCosts.Part.EQUIPMENT));
    }

    @Inject(method = "checkIsEquipment(Lnet/minecraft/world/item/ItemStack;)Z", at = @At("RETURN"), require = 0, remap = false)
    private void jet$equipmentEnd(CallbackInfoReturnable<?> ci, @Share("jetEQUIPMENT") LocalIntRef token) {
        StageCosts.end(token.get());
    }
}

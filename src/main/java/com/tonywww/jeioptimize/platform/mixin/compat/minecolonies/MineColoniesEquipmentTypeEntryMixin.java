package com.tonywww.jeioptimize.platform.mixin.compat.minecolonies;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.compat.minecolonies.MineColoniesJeiToolScanCache;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Pseudo
@Mixin(targets = "com.minecolonies.api.equipment.registry.EquipmentTypeEntry", remap = false, priority = 500)
public abstract class MineColoniesEquipmentTypeEntryMixin {
    @ModifyReturnValue(method = "checkIsEquipment(Lnet/minecraft/world/item/ItemStack;)Z", at = @At("RETURN"))
    private boolean jeiOptimize$rememberEquipment(boolean accepted, ItemStack stack) {
        MineColoniesJeiToolScanCache.rememberEquipment(this, stack, accepted);
        return accepted;
    }

    @WrapOperation(
        method = "getMiningLevel(Lnet/minecraft/world/item/ItemStack;)I",
        at = @At(value = "INVOKE", target = "Lcom/minecolonies/api/equipment/registry/EquipmentTypeEntry;"
            + "checkIsEquipment(Lnet/minecraft/world/item/ItemStack;)Z"),
        require = 0
    )
    private boolean jeiOptimize$reuseEquipment(@Coerce Object type, ItemStack stack, Operation<Boolean> original) {
        if (MineColoniesJeiToolScanCache.takeEquipmentMatch(type, stack)) {
            return true;
        }
        try {
            return original.call(type, stack);
        } finally {
            // A miss calls checkIsEquipment, whose return hook must not arm the next lookup.
            MineColoniesJeiToolScanCache.clearMatch();
        }
    }
}

package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.tonywww.jeioptimize.core.recipe.JeiRecipeGenerationLimiter;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * JEI asks each enchantment whether it applies to each item while generating anvil recipes. Forge JEI and
 * early NeoForge 1.21.1 builds pass only the item; later NeoForge builds also pass a platform helper.
 */
@Pseudo
@Mixin(targets = "mezz.jei.library.plugins.vanilla.anvil.AnvilRecipeMaker$EnchantmentData", remap = false)
public abstract class AnvilEnchantmentRepresentativeMixin {
    @Inject(
        method = {
            "canEnchant(Lnet/minecraft/world/item/ItemStack;)Z",
            "canEnchant(Lmezz/jei/common/platform/IPlatformItemStackHelper;Lnet/minecraft/world/item/ItemStack;)Z"
        },
        // Later returns are false exception fallbacks that may reuse this and argument slots.
        at = @At(value = "RETURN", ordinal = 0),
        cancellable = true,
        require = 1
    )
    private void jeiOptimize$limitCompatibleItems(
        CallbackInfoReturnable<Boolean> callbackInfo,
        @Local(argsOnly = true) ItemStack ingredient
    ) {
        if (Boolean.TRUE.equals(callbackInfo.getReturnValue())
            && !JeiRecipeGenerationLimiter.shouldKeepAnvil(this, ingredient)) {
            callbackInfo.setReturnValue(false);
        }
    }
}

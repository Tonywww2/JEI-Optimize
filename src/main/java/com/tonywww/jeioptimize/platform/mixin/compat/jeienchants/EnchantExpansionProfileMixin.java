package com.tonywww.jeioptimize.platform.mixin.compat.jeienchants;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.diagnostics.client.RecipeWork;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Count real accesses, including the second read of the incompatible book list. */
@Pseudo
@Mixin(targets = "net.yiran.jei_enchants.jei.recipes.EnchantJeiRecipe", remap = false)
public abstract class EnchantExpansionProfileMixin {
    @Inject(method = "getAllEnchantedBooks(Lnet/minecraft/world/item/enchantment/Enchantment;)Ljava/util/List;",
        at = @At("HEAD"), require = 1)
    private static void jet$startAllEnchantedBooks(CallbackInfoReturnable<List<?>> ci,
        @Share("jetgetAllEnchantedBooks") LocalRef<StartupProfile.Phase> sample) {
        sample.set(RecipeWork.expansion("enchants-books"));
    }

    @Inject(method = "getAllEnchantedBooks(Lnet/minecraft/world/item/enchantment/Enchantment;)Ljava/util/List;",
        at = @At("RETURN"), require = 1)
    private static void jet$endAllEnchantedBooks(CallbackInfoReturnable<List<?>> ci,
        @Share("jetgetAllEnchantedBooks") LocalRef<StartupProfile.Phase> sample) {
        if (sample.get() != null) {
            sample.get().count = ci.getReturnValue() == null ? -1 : ci.getReturnValue().size();
            sample.get().close();
        }
    }

    @Inject(method = "getCanEnchantItem(Lnet/minecraft/world/item/enchantment/Enchantment;)Ljava/util/List;",
        at = @At("HEAD"), require = 1)
    private static void jet$startCanEnchantItem(CallbackInfoReturnable<List<?>> ci,
        @Share("jetgetCanEnchantItem") LocalRef<StartupProfile.Phase> sample) {
        sample.set(RecipeWork.expansion("enchants-items"));
    }

    @Inject(method = "getCanEnchantItem(Lnet/minecraft/world/item/enchantment/Enchantment;)Ljava/util/List;",
        at = @At("RETURN"), require = 1)
    private static void jet$endCanEnchantItem(CallbackInfoReturnable<List<?>> ci,
        @Share("jetgetCanEnchantItem") LocalRef<StartupProfile.Phase> sample) {
        if (sample.get() != null) {
            sample.get().count = ci.getReturnValue() == null ? -1 : ci.getReturnValue().size();
            sample.get().close();
        }
    }

    @Inject(method = "getUnCompatibleEnchantBook(Lnet/minecraft/world/item/enchantment/Enchantment;)Ljava/util/List;",
        at = @At("HEAD"), require = 1)
    private static void jet$startUnCompatibleEnchantBook(CallbackInfoReturnable<List<?>> ci,
        @Share("jetgetUnCompatibleEnchantBook") LocalRef<StartupProfile.Phase> sample) {
        sample.set(RecipeWork.expansion("enchants-incompatible"));
    }

    @Inject(method = "getUnCompatibleEnchantBook(Lnet/minecraft/world/item/enchantment/Enchantment;)Ljava/util/List;",
        at = @At("RETURN"), require = 1)
    private static void jet$endUnCompatibleEnchantBook(CallbackInfoReturnable<List<?>> ci,
        @Share("jetgetUnCompatibleEnchantBook") LocalRef<StartupProfile.Phase> sample) {
        if (sample.get() != null) {
            sample.get().count = ci.getReturnValue() == null ? -1 : ci.getReturnValue().size();
            sample.get().close();
        }
    }
}

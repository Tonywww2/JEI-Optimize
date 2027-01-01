package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.tonywww.jeioptimize.core.diagnostics.client.StageCosts;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Optional diagnostics. Getter scope is owned by the build, independently of the selected search backend. */
public final class TooltipCostMixin {
    private TooltipCostMixin() {}

    @Pseudo
    //? if forge {
    @Mixin(targets = "net.minecraftforge.event.ForgeEventFactory", remap = false)
    //?} else {
    /*@Mixin(targets = "net.neoforged.neoforge.event.EventHooks", remap = false)
    *///?}
    public abstract static class Listeners {
        @Inject(method = "onItemTooltip", at = @At("HEAD"), require = 0, remap = false)
        private static void jet$tooltip_eventStart(CallbackInfoReturnable<?> ci, @Share("jetTOOLTIP_EVENT") LocalIntRef token) {
            token.set(StageCosts.start(StageCosts.Part.TOOLTIP_EVENT));
        }

        @Inject(method = "onItemTooltip", at = @At("RETURN"), require = 0, remap = false)
        private static void jet$tooltip_eventEnd(CallbackInfoReturnable<?> ci, @Share("jetTOOLTIP_EVENT") LocalIntRef token) {
            StageCosts.end(token.get());
        }
    }

    @Mixin(ItemStack.class)
    public abstract static class Vanilla {
        //? if forge {
        @Inject(method = "appendEnchantmentNames", at = @At("HEAD"), require = 0)
        private static void jet$enchantmentsStart(CallbackInfo ci, @Share("jetENCHANTMENTS") LocalIntRef token) {
            token.set(StageCosts.start(StageCosts.Part.ENCHANTMENTS));
        }

        @Inject(method = "appendEnchantmentNames", at = @At("RETURN"), require = 0)
        private static void jet$enchantmentsEnd(CallbackInfo ci, @Share("jetENCHANTMENTS") LocalIntRef token) {
            StageCosts.end(token.get());
        }

        @Inject(method = "getAttributeModifiers(Lnet/minecraft/world/entity/EquipmentSlot;)Lcom/google/common/collect/Multimap;", at = @At("HEAD"), require = 0)
        private void jet$attributesStart(CallbackInfoReturnable<?> ci, @Share("jetATTRIBUTES") LocalIntRef token) {
            token.set(StageCosts.start(StageCosts.Part.ATTRIBUTES));
        }

        @Inject(method = "getAttributeModifiers(Lnet/minecraft/world/entity/EquipmentSlot;)Lcom/google/common/collect/Multimap;", at = @At("RETURN"), require = 0)
        private void jet$attributesEnd(CallbackInfoReturnable<?> ci, @Share("jetATTRIBUTES") LocalIntRef token) {
            StageCosts.end(token.get());
        }
        //?}
        //? if >=26.1 {
        /*@Inject(method = "addAttributeTooltips", at = @At("HEAD"), require = 0, remap = false)
        private void jet$attributesStart(CallbackInfo ci, @Share("jetATTRIBUTES") LocalIntRef token) {
            token.set(StageCosts.start(StageCosts.Part.ATTRIBUTES));
        }

        @Inject(method = "addAttributeTooltips", at = @At("RETURN"), require = 0, remap = false)
        private void jet$attributesEnd(CallbackInfo ci, @Share("jetATTRIBUTES") LocalIntRef token) {
            StageCosts.end(token.get());
        }
        *///?}
    }

    @Pseudo
    @Mixin(targets = "net.minecraft.world.item.enchantment.ItemEnchantments", remap = false)
    public abstract static class Components {
        @Inject(method = "addToTooltip", at = @At("HEAD"), require = 0, remap = false)
        private void jet$enchantmentsStart(CallbackInfo ci, @Share("jetENCHANTMENTS") LocalIntRef token) {
            token.set(StageCosts.start(StageCosts.Part.ENCHANTMENTS));
        }

        @Inject(method = "addToTooltip", at = @At("RETURN"), require = 0, remap = false)
        private void jet$enchantmentsEnd(CallbackInfo ci, @Share("jetENCHANTMENTS") LocalIntRef token) {
            StageCosts.end(token.get());
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.gui.ingredients.ListElementInfoTooltip", remap = false)
    public abstract static class LegacyText {
        @Inject(method = "getStrings()Ljava/util/Set;", at = @At("HEAD"), require = 0, remap = false)
        private void jet$textStart(CallbackInfoReturnable<?> ci, @Share("jetTEXT") LocalIntRef token) {
            token.set(StageCosts.start(StageCosts.Part.TEXT));
        }

        @Inject(method = "getStrings()Ljava/util/Set;", at = @At("RETURN"), require = 0, remap = false)
        private void jet$textEnd(CallbackInfoReturnable<?> ci, @Share("jetTEXT") LocalIntRef token) {
            StageCosts.end(token.get());
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.gui.ingredients.ListElementInfo", remap = false)
    public abstract static class Text {
        @Inject(method = "getStrings(Ljava/util/List;)Ljava/util/Set;", at = @At("HEAD"), require = 0, remap = false)
        private static void jet$textStart(CallbackInfoReturnable<?> ci, @Share("jetTEXT") LocalIntRef token) {
            token.set(StageCosts.start(StageCosts.Part.TEXT));
        }

        @Inject(method = "getStrings(Ljava/util/List;)Ljava/util/Set;", at = @At("RETURN"), require = 0, remap = false)
        private static void jet$textEnd(CallbackInfoReturnable<?> ci, @Share("jetTEXT") LocalIntRef token) {
            StageCosts.end(token.get());
        }

        @Inject(method = "addSplitStrings(Ljava/util/Set;Ljava/lang/String;)V", at = @At("HEAD"), require = 0, remap = false)
        private static void jet$splitStart(CallbackInfo ci, @Share("jetSPLIT") LocalIntRef token) {
            token.set(StageCosts.start(StageCosts.Part.SPLIT));
        }

        @Inject(method = "addSplitStrings(Ljava/util/Set;Ljava/lang/String;)V", at = @At("RETURN"), require = 0, remap = false)
        private static void jet$splitEnd(CallbackInfo ci, @Share("jetSPLIT") LocalIntRef token) {
            StageCosts.end(token.get());
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.gui.search.ElementSearch", remap = false)
    public abstract static class Storage {
        @WrapOperation(method = "add(Lmezz/jei/gui/ingredients/IListElementInfo;Lmezz/jei/api/runtime/IIngredientManager;)V",
            at = @At(value = "INVOKE", target = "Lmezz/jei/core/search/ISearchStorage;put(Ljava/lang/String;Ljava/lang/Object;)V"),
            require = 0)
        private void jet$legacyPut(@Coerce Object storage, String text, Object item, Operation<Void> original) {
            int token = StageCosts.start(StageCosts.Part.INDEX_PUT);
            try {
                original.call(storage, text, item);
            } finally {
                StageCosts.end(token);
            }
        }

        @WrapOperation(method = "putIfNotBlank(Lmezz/jei/api/search/ISearchStorage;Ljava/lang/String;Ljava/lang/Object;)V",
            at = @At(value = "INVOKE", target = "Lmezz/jei/api/search/ISearchStorage;put(Ljava/lang/String;Ljava/lang/Object;)V"),
            require = 0)
        private static void jet$put0(@Coerce Object storage, String text, Object item, Operation<Void> original) {
            int token = StageCosts.start(StageCosts.Part.INDEX_PUT);
            try {
                original.call(storage, text, item);
            } finally {
                StageCosts.end(token);
            }
        }

        @WrapOperation(method = "putIfNotBlank(Lmezz/jei/api/search/ISearchStorageBuilder;Ljava/lang/String;Ljava/lang/Object;)V",
            at = @At(value = "INVOKE", target = "Lmezz/jei/api/search/ISearchStorageBuilder;put(Ljava/lang/String;Ljava/lang/Object;)V"),
            require = 0)
        private static void jet$put1(@Coerce Object storage, String text, Object item, Operation<Void> original) {
            int token = StageCosts.start(StageCosts.Part.INDEX_PUT);
            try {
                original.call(storage, text, item);
            } finally {
                StageCosts.end(token);
            }
        }
    }
}

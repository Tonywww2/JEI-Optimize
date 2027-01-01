package com.tonywww.jeioptimize.platform.mixin;

//? if forge {
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.recipe.GrindstoneCandidates;
import com.tonywww.jeioptimize.platform.jei.selection.GrindstoneCandidateContract;
import com.tonywww.jeioptimize.platform.recipe.GrindstoneDefaults;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Iterator;
import java.util.List;
//?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "mezz.jei.library.plugins.vanilla.grindstone.GrindstoneRecipeMaker", remap = false)
public abstract class GrindstoneCandidatesMixin {
    //? if forge {
    @ModifyExpressionValue(method = GrindstoneCandidateContract.METHOD, at = @At(value = "INVOKE",
        target = "Ljava/util/List;iterator()Ljava/util/Iterator;", ordinal = 1), require = 1, allow = 1)
    private static Iterator<Item> jet$items(Iterator<Item> original, @Local(index = 5) List<Item> items,
                                            @Share("jetItems") LocalRef<GrindstoneCandidates<Item>> state) {
        var candidates = state.get();
        if (!GrindstoneCandidateContract.stableDefaults() || !GrindstoneDefaults.canObserve(items, original)
            || !JeiOptFeatureFlags.optimizeGrindstoneRepresentatives()) {
            state.set(null);
            return original;
        }
        if (candidates != null) {
            return candidates.nextPass(items, original);
        }
        state.set(new GrindstoneCandidates<>(items));
        return original;
    }

    @ModifyExpressionValue(method = GrindstoneCandidateContract.METHOD, at = {
        @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;isEnchantable()Z", remap = false),
        @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;m_41792_()Z", remap = false)
    }, remap = false, require = 1, allow = 1)
    private static boolean jet$record(boolean accepted, @Local(index = 12) Item item, @Local(index = 13) ItemStack stack,
                                      @Share("jetItems") LocalRef<GrindstoneCandidates<Item>> state) {
        var candidates = state.get();
        if (candidates != null && candidates.observing()) {
            candidates.record(item, !accepted && GrindstoneDefaults.isStableRejection(item, stack));
        }
        return accepted;
    }

    @Inject(method = GrindstoneCandidateContract.METHOD, at = @At("RETURN"), require = 1, allow = 1)
    private static void jet$statistics(CallbackInfoReturnable<?> ci,
                                       @Share("jetItems") LocalRef<GrindstoneCandidates<Item>> state) {
        var candidates = state.get();
        if (JeiOptFeatureFlags.pluginTiming() || com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile.active()) {
            ModInfo.LOGGER.info("JET grindstone candidate reuse active={}, skipped default stack constructions={}",
                candidates != null, candidates == null ? 0 : candidates.skipped());
        }
    }
    //?}
}

package com.tonywww.jeioptimize.platform.mixin.compat.slashblade;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.platform.compat.candidates.ItemCandidates;
import mezz.jei.api.runtime.IIngredientManager;
import net.minecraft.world.item.Items;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

/** Keep the original filter, list materialization, removals and enchantment recipe lookup. */
@Pseudo
@Mixin(targets = "com.tonywww.slashblade_sendims.compat.jei.JEICompat", remap = false)
public abstract class SendimsRuntimeMixin {
    @WrapOperation(
        method = "onRuntimeAvailable(Lmezz/jei/api/runtime/IJeiRuntime;)V",
        at = @At(value = "INVOKE", target = "Ljava/util/Collection;stream()Ljava/util/stream/Stream;", ordinal = 0),
        require = 1, allow = 1
    )
    private Stream<?> jet$bookCandidates(Collection<?> entries, Operation<Stream<?>> original,
                                          @Local(index = 2) IIngredientManager manager) {
        if (JeiOptFeatureFlags.enabled() && entries.size() >= 4096) {
            ItemCandidates directory = ItemCandidates.typed(manager, entries.size());
            if (directory != null) {
                var matches = directory.select(List.of(Items.ENCHANTED_BOOK));
                if (matches != null) {
                    if (Boolean.getBoolean("jet.benchmark")) {
                        ModInfo.LOGGER.info("JET Sendims books: source={}, candidates={}, reused={}",
                            entries.size(), matches.size(), directory.reused());
                    }
                    return matches.stream().map(ItemCandidates::resolve);
                }
            }
        }
        return original.call(entries);
    }
}

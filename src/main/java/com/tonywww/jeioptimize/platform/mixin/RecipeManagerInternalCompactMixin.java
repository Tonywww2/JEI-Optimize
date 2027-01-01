package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.recipe.client.RecipeIndexCompaction;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "mezz.jei.library.recipes.RecipeManagerInternal", remap = false)
public abstract class RecipeManagerInternalCompactMixin {
    private static final ThreadLocal<Boolean> JEI_OPTIMIZE_RUNNING_DELAYED_COMPACT = ThreadLocal.withInitial(() -> false);

    @Shadow
    public abstract void compact();

    @Inject(method = "compact", at = @At("HEAD"), cancellable = true)
    private void jeiOptimize$delayCompact(CallbackInfo callbackInfo) {
        if (!JeiOptFeatureFlags.delayCompact() || JEI_OPTIMIZE_RUNNING_DELAYED_COMPACT.get()) {
            return;
        }

        callbackInfo.cancel();
        // compact() trims the very recipe lists JEI keeps serving queries from, so it has to stay on
        // the main thread. Running it from a client tick still keeps it off the blocking JEI start.
        JeiOptClientTickQueue.enqueue(new RecipeIndexCompaction(this::jeiOptimize$runCompact));
    }

    private void jeiOptimize$runCompact() {
        JEI_OPTIMIZE_RUNNING_DELAYED_COMPACT.set(true);
        try {
            compact();
        } finally {
            JEI_OPTIMIZE_RUNNING_DELAYED_COMPACT.remove();
        }
    }
}

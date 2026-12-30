package com.tonywww.jeioptimize.platform.mixin.compat.placebo;

import com.tonywww.jeioptimize.core.index.client.IndexBatchContext;
//? if >=26.1 {
/*import net.minecraft.core.component.DataComponentType;
*///?}
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Keep Placebo's cache invalidation intact. Each component is read again for every invocation. */
@Pseudo
@Mixin(targets = "dev.shadowsoffire.placebo.util.CachedObject", remap = false)
public abstract class CachedObjectMixin {
    @Inject(method = "lambda$hashComponents$0(Ljava/util/List;Lnet/minecraft/world/item/ItemStack;)I",
        at = @At("HEAD"), cancellable = true, require = 1)
    private static void jeiopt$hashComponents(List<?> components, ItemStack stack, CallbackInfoReturnable<Integer> result) {
        //? if >=26.1 {
        /*IndexBatchContext batch = IndexBatchContext.current();
        if (batch == null || stack == null || components.isEmpty() || components.size() > 3) {
            return;
        }
        // The verified lambda maps all values before Arrays.hashCode invokes any hashCode method.
        Object first = stack.get((DataComponentType<?>) components.get(0));
        Object second = components.size() >= 2 ? stack.get((DataComponentType<?>) components.get(1)) : null;
        Object third = components.size() == 3 ? stack.get((DataComponentType<?>) components.get(2)) : null;
        batch.recordComponentCheck();
        int hash = jeiopt$append(1, first);
        hash = jeiopt$append(hash, second);
        result.setReturnValue(jeiopt$append(hash, third));
        *///?}
    }

    @Unique
    private static int jeiopt$append(int hash, Object component) {
        return component == null ? hash : 31 * hash + component.hashCode();
    }
}

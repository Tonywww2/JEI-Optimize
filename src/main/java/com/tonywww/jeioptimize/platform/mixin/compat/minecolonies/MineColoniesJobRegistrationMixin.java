package com.tonywww.jeioptimize.platform.mixin.compat.minecolonies;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.compat.minecolonies.client.MineColoniesJobTools;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.BiConsumer;

@Pseudo
@Mixin(targets = "com.minecolonies.core.compatibility.jei.JEIPlugin", remap = false)
public abstract class MineColoniesJobRegistrationMixin {
    @WrapOperation(
        method = "addJobBasedRecipes(Ljava/util/Map;Ljava/util/List;"
            + "Lcom/minecolonies/core/compatibility/jei/JobBasedRecipeCategory;Ljava/util/function/BiConsumer;"
            + "Lnet/minecraft/world/level/Level;)V",
        at = @At(value = "INVOKE", target = "Ljava/util/function/BiConsumer;accept(Ljava/lang/Object;Ljava/lang/Object;)V"),
        require = 1, allow = 1
    )
    private void jeiopt$registerJob(BiConsumer<?, ?> consumer, Object type, Object recipes, Operation<Void> original) {
        if (JeiOptFeatureFlags.cacheMineColoniesToolScan() && recipes instanceof List<?> list && list.size() > 1) {
            MineColoniesJobTools.register(() -> original.call(consumer, type, recipes));
        } else {
            original.call(consumer, type, recipes);
        }
    }
}

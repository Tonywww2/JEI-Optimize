package com.tonywww.jeioptimize.platform.mixin.accessor;

import com.tonywww.jeioptimize.compat.sophisticatedstorage.SophisticatedStorageShulkerRecipeAccess;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(
    targets = "net.p3pp3rf1y.sophisticatedstorage.crafting.ShulkerBoxFromVanillaShapelessRecipe",
    remap = false
)
public abstract class SophisticatedStorageShulkerRecipeAccessor implements SophisticatedStorageShulkerRecipeAccess {
    @Accessor(value = "compose", remap = false)
    @Override
    public abstract ShapelessRecipe jeiOptimize$getCompose();
}
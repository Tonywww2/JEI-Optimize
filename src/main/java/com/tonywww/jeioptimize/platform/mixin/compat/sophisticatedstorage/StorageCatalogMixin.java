package com.tonywww.jeioptimize.platform.mixin.compat.sophisticatedstorage;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The original predicate excludes other namespaces, but first tries to create their (possibly dynamic) output. */
@Pseudo
@Mixin(targets = "net.p3pp3rf1y.sophisticatedstorage.compat.recipeviewers.common.StorageRecipeViewerDisplays", remap = false)
public abstract class StorageCatalogMixin {
    @Inject(method = "isBaseStorageRecipe(Lnet/minecraft/world/item/crafting/RecipeHolder;)Z",
        at = @At("HEAD"), cancellable = true, require = 1)
    private static void jeiopt$checkNamespaceFirst(@Coerce Object holder, CallbackInfoReturnable<Boolean> callback) {
        //? if >=26.1 {
        /*if (holder instanceof net.minecraft.world.item.crafting.RecipeHolder<?> recipe
            && !"sophisticatedstorage".equals(recipe.id().identifier().getNamespace())) {
            callback.setReturnValue(false);
        }
        *///?}
    }
}

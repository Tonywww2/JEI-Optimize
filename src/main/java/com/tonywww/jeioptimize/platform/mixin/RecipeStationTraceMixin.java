package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;
import com.tonywww.jeioptimize.platform.jei.selection.RecipeTraceContract;
import mezz.jei.api.ingredients.ITypedIngredient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Category stations are registered separately from the slots declared on individual recipes. */
@Pseudo
//? if >=26.1 {
/*@Mixin(targets = "mezz.jei.library.recipes.collect.RecipeIngredientRoleMap", remap = false)
*///?} else {
@Mixin(targets = "mezz.jei.library.recipes.collect.RecipeMap", remap = false)
//?}
public abstract class RecipeStationTraceMixin {
    @Inject(method = RecipeTraceContract.STATION, at = @At("HEAD"), require = 1)
    private void jet$stationStart(mezz.jei.api.recipe.RecipeType<?> category, ITypedIngredient<?> station, CallbackInfo ci,
        @Share("jetstation") LocalRef<Runnable> saved) {
        saved.set(() -> StartupTrace.station(category.getUid().toString(), station));
    }

    @Inject(method = RecipeTraceContract.STATION, at = @At("RETURN"), require = 1)
    private void jet$station(CallbackInfo ci, @Share("jetstation") LocalRef<Runnable> saved) {
        saved.get().run();
    }
}

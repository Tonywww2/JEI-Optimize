package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;
import com.tonywww.jeioptimize.platform.jei.selection.RecipeTraceContract;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.recipe.RecipeIngredientRole;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import java.util.List;

/** Correctness-only trace of the original calls, including rows that JEI rejects. */
public final class RecipeTraceMixin {
    private RecipeTraceMixin() {}

    @Pseudo
    @Mixin(targets = "mezz.jei.library.recipes.collect.RecipeMap", remap = false)
    public abstract static class Roles {
        @Shadow @Final private RecipeIngredientRole role;

        @Inject(method = "getIngredientUid" + RecipeTraceContract.UID, at = @At("RETURN"), require = 2, allow = 2)
        private void jet$uid(CallbackInfoReturnable<Object> ci, @Local(index = 2) IIngredientType<?> type,
                             @Local(index = 3) Object ingredient) {
            StartupTrace.ingredient(role.name(), type, ingredient, ci.getReturnValue());
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.recipes.collect.RecipeIngredientTable", remap = false)
    public abstract static class Table {
        @Inject(method = "add" + RecipeTraceContract.WRITE, at = @At("HEAD"), require = 1)
        private void jet$writeStart(Object recipe, mezz.jei.api.recipe.RecipeType<?> type, Collection<?> keys, CallbackInfo ci,
            @Share("jetwrite") LocalRef<Runnable> saved) {
            saved.set(() -> StartupTrace.written(keys));
        }

        @Inject(method = "add" + RecipeTraceContract.WRITE, at = @At("RETURN"), require = 1)
        private void jet$write(CallbackInfo ci, @Share("jetwrite") LocalRef<Runnable> saved) {
            saved.get().run();
        }

        @Inject(method = "get" + RecipeTraceContract.GET, at = @At("HEAD"), require = 1)
        private void jet$lookupStart(mezz.jei.api.recipe.RecipeType<?> type, Object uid, CallbackInfoReturnable<List<?>> ci,
            @Share("jetlookup") LocalRef<java.util.function.Consumer<List<?>>> saved) {
            saved.set(result -> StartupTrace.lookup("legacy-get", type.getUid().toString(), uid, result));
        }

        @Inject(method = "get" + RecipeTraceContract.GET, at = @At("RETURN"), require = 1)
        private void jet$lookup(CallbackInfoReturnable<List<?>> ci, @Share("jetlookup") LocalRef<java.util.function.Consumer<List<?>>> saved) {
            saved.get().accept(ci.getReturnValue());
        }
    }
}

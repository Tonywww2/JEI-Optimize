package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Collection;

/** Observe completed operations. Do not wrap the runtime or suppress listener delivery. */
@Pseudo
@Mixin(targets = "mezz.jei.library.recipes.RecipeManagerInternal", remap = false)
public abstract class RecipeVisibilityTraceMixin {
    @Inject(method = "hideRecipes", at = @At("HEAD"), require = 1)
    private void jet$hideRecipesStart(mezz.jei.api.recipe.RecipeType<?> category, Collection<?> entries, CallbackInfo ci,
        @Share("jethideRecipes") LocalRef<Runnable> saved) {
        saved.set(() -> StartupTrace.edit("hideRecipes", category.getUid().toString(), entries));
    }

    @Inject(method = "hideRecipes", at = @At("RETURN"), require = 1)
    private void jet$hideRecipes(CallbackInfo ci, @Share("jethideRecipes") LocalRef<Runnable> saved) {
        saved.get().run();
    }

    @Inject(method = "unhideRecipes", at = @At("HEAD"), require = 1)
    private void jet$unhideRecipesStart(mezz.jei.api.recipe.RecipeType<?> category, Collection<?> entries, CallbackInfo ci,
        @Share("jetunhideRecipes") LocalRef<Runnable> saved) {
        saved.set(() -> StartupTrace.edit("unhideRecipes", category.getUid().toString(), entries));
    }

    @Inject(method = "unhideRecipes", at = @At("RETURN"), require = 1)
    private void jet$unhideRecipes(CallbackInfo ci, @Share("jetunhideRecipes") LocalRef<Runnable> saved) {
        saved.get().run();
    }

    @Inject(method = "hideRecipeCategory", at = @At("HEAD"), require = 1)
    private void jet$hideRecipeCategoryStart(mezz.jei.api.recipe.RecipeType<?> category, CallbackInfo ci,
        @Share("jethideRecipeCategory") LocalRef<Runnable> saved) {
        saved.set(() -> StartupTrace.edit("hideRecipeCategory", category.getUid().toString(), null));
    }

    @Inject(method = "hideRecipeCategory", at = @At("RETURN"), require = 1)
    private void jet$hideRecipeCategory(CallbackInfo ci, @Share("jethideRecipeCategory") LocalRef<Runnable> saved) {
        saved.get().run();
    }

    @Inject(method = "unhideRecipeCategory", at = @At("HEAD"), require = 1)
    private void jet$unhideRecipeCategoryStart(mezz.jei.api.recipe.RecipeType<?> category, CallbackInfo ci,
        @Share("jetunhideRecipeCategory") LocalRef<Runnable> saved) {
        saved.set(() -> StartupTrace.edit("unhideRecipeCategory", category.getUid().toString(), null));
    }

    @Inject(method = "unhideRecipeCategory", at = @At("RETURN"), require = 1)
    private void jet$unhideRecipeCategory(CallbackInfo ci, @Share("jetunhideRecipeCategory") LocalRef<Runnable> saved) {
        saved.get().run();
    }
}

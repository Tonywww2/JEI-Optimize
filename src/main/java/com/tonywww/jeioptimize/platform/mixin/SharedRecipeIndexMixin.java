package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.recipe.client.SharedRecipeIndex;
import com.tonywww.jeioptimize.platform.jei.selection.RecipeIndexContract;
import mezz.jei.api.ingredients.IIngredientType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import java.util.Collections;
import java.util.List;

/** Mutually exclusive adapters. All methods of the selected ABI must apply together. */
public final class SharedRecipeIndexMixin {
    private SharedRecipeIndexMixin() {}

    @Pseudo
    @Mixin(targets = "mezz.jei.library.recipes.collect.IngredientToRecipesMap", remap = false)
    public abstract static class Legacy {
        @Unique private SharedRecipeIndex<Object> jet$index;

        @Inject(method = "add", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
        private void jet$add(Object recipe, Collection<?> uids, CallbackInfo ci) {
            if (jet$index == null) {
                jet$index = new SharedRecipeIndex<>();
            }
            jet$index.addLegacy(recipe, uids);
            ci.cancel();
        }

        @Inject(method = "get" + RecipeIndexContract.LEGACY_GET, at = @At("HEAD"),
            remap = false, cancellable = true, require = 1, allow = 1)
        private void jet$get(Object uid,
            CallbackInfoReturnable<List<Object>> result) {
            result.setReturnValue(jet$index == null ? Collections.emptyList() : jet$index.get(null, uid));
        }

        @Inject(method = "compact", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
        private void jet$compact(CallbackInfo ci) {
            if (jet$index != null) {
                jet$index.compact();
            }
            ci.cancel();
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.recipes.collect.IngredientToRecipesMap", remap = false)
    public abstract static class Exact {
        @Unique private SharedRecipeIndex<Object> jet$index;

        @Inject(method = "addExact", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
        private void jet$addExact(Object recipe, IIngredientType<?> type, Object uid, CallbackInfo ci) {
            if (jet$index == null) {
                jet$index = new SharedRecipeIndex<>();
            }
            jet$index.addExact(recipe, type, uid);
            ci.cancel();
        }

        @Inject(method = "get" + RecipeIndexContract.EXACT_GET, at = @At("HEAD"),
            remap = false, cancellable = true, require = 1, allow = 1)
        private void jet$get(IIngredientType<?> type, Object uid,
            CallbackInfoReturnable<List<Object>> result) {
            result.setReturnValue(jet$index == null ? Collections.emptyList() : jet$index.get(type, uid));
        }

        @Inject(method = "compact", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
        private void jet$compact(CallbackInfo ci) {
            if (jet$index != null) {
                jet$index.compact();
            }
            ci.cancel();
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.recipes.collect.IngredientToRecipesMap", remap = false)
    public abstract static class Grouped {
        @Unique private SharedRecipeIndex<Object> jet$index;

        @Inject(method = "addExact", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
        private void jet$addExact(Object recipe, IIngredientType<?> type, Object uid, CallbackInfo ci) {
            if (jet$index == null) {
                jet$index = new SharedRecipeIndex<>();
            }
            jet$index.addExact(recipe, type, uid);
            ci.cancel();
        }

        @Inject(method = "addGrouping", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
        private void jet$addGrouping(Object recipe, IIngredientType<?> type, Object uid, CallbackInfo ci) {
            if (jet$index == null) {
                jet$index = new SharedRecipeIndex<>();
            }
            jet$index.addGrouping(recipe, type, uid);
            ci.cancel();
        }

        @Inject(method = "get" + RecipeIndexContract.GROUPED_GET, at = @At("HEAD"),
            remap = false, cancellable = true, require = 1, allow = 1)
        private void jet$get(IIngredientType<?> type, Object uid, Object groupingUid,
            CallbackInfoReturnable<List<Object>> result) {
            result.setReturnValue(jet$index == null ? Collections.emptyList() : jet$index.get(type, uid, groupingUid));
        }

        @Inject(method = "compact", at = @At("HEAD"), cancellable = true, require = 1, allow = 1)
        private void jet$compact(CallbackInfo ci) {
            if (jet$index != null) {
                jet$index.compact();
            }
            ci.cancel();
        }
    }
}

package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.platform.jei.selection.CategoryVisibilityContract;
import com.tonywww.jeioptimize.platform.recipe.client.CategoryProjection;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Collection;
import java.util.List;
import java.util.stream.Stream;

public final class CategoryVisibilityMixin {
    private CategoryVisibilityMixin() {}

    @Pseudo
    @Mixin(targets = "mezz.jei.library.recipes.RecipeManagerInternal", remap = false)
    public abstract static class Enumeration {
        //? if >=26.1 {
        /*@Shadow @Final private List<?> recipeTypes;
        @Shadow @Final private mezz.jei.library.config.RecipeCategorySortingConfig recipeCategorySortingConfig;

        @WrapOperation(method = "getRecipeCategoriesCached" + CategoryVisibilityContract.COLLECTION,
            at = @At(value = "INVOKE", target = CategoryVisibilityContract.TO_LIST), require = 1, allow = 1)
        private List<?> jet$enumerate(Stream<?> categories, Operation<List<?>> original) {
            try (var scope = CategoryProjection.open(recipeCategorySortingConfig, recipeTypes)) {
                List<?> result = original.call(categories);
                if (StartupTrace.ENABLED) {
                    StartupTrace.row("category-list", result.size());
                    for (Object element : result) {
                        StartupTrace.row("category-entry", scope.nameOf(element));
                    }
                }
                return result;
            }
        }
        *///?}
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.config.RecipeCategorySortingConfig", remap = false)
    public abstract static class Names {
        //? if >=26.1 {
        /*@Shadow @Final private net.mezzdev.config.api.sorting.ISortingConfig<String> sortingConfig;

        @Inject(method = "isRecipeCategoryVisible" + CategoryVisibilityContract.VISIBLE, at = @At("HEAD"))
        private void jet$saveTypes(Collection<?> types, mezz.jei.api.recipe.types.IRecipeType<?> type,
                                   CallbackInfoReturnable<Boolean> ci, @Share("jetTypes") LocalRef<Collection<?>> saved) {
            saved.set(types);
        }

        @WrapOperation(method = "isRecipeCategoryVisible" + CategoryVisibilityContract.VISIBLE,
            at = @At(value = "INVOKE", target = CategoryVisibilityContract.TO_LIST), require = 1, allow = 1)
        private List<String> jet$project(Stream<String> names, Operation<List<String>> original,
                                        @Share("jetTypes") LocalRef<Collection<?>> saved) {
            CategoryProjection scope = CategoryProjection.current(this, saved.get(), sortingConfig);
            if (scope == null) return original.call(names);
            return scope.project(() -> original.call(names));
        }
        *///?}
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.recipes.RecipeManagerInternal", remap = false)
    public abstract static class Identity {
        //? if >=26.1 {
        /*@WrapOperation(method = CategoryVisibilityContract.HIDDEN,
            at = @At(value = "INVOKE", target = CategoryVisibilityContract.GET_TYPE), require = 1, allow = 1)
        private mezz.jei.api.recipe.types.IRecipeType<?> jet$identify(mezz.jei.api.recipe.category.IRecipeCategory<?> category,
            Operation<mezz.jei.api.recipe.types.IRecipeType<?>> original) {
            var type = original.call(category);
            CategoryProjection.observeType(category, type);
            return type;
        }
        *///?}
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.config.RecipeCategorySortingConfig", remap = false)
    public abstract static class Decision {
        //? if >=26.1 {
        /*@Inject(method = "isRecipeCategoryVisible" + CategoryVisibilityContract.VISIBLE, at = @At("HEAD"))
        private void jet$saveType(Collection<?> types, mezz.jei.api.recipe.types.IRecipeType<?> type,
                                  CallbackInfoReturnable<Boolean> ci, @Share("jetType") LocalRef<Object> saved) {
            saved.set(type);
        }

        @WrapOperation(method = "isRecipeCategoryVisible" + CategoryVisibilityContract.VISIBLE,
            at = @At(value = "INVOKE", target = "Lnet/mezzdev/config/api/sorting/ISortingConfig;isVisible(Ljava/util/Collection;Ljava/lang/Object;)Z"),
            require = 1, allow = 1)
        private boolean jet$decision(net.mezzdev.config.api.sorting.ISortingConfig<?> config,
                                     Collection<?> names, Object name, Operation<Boolean> original,
                                     @Share("jetType") LocalRef<Object> saved) {
            boolean visible = original.call(config, names, name);
            if (name instanceof String key && CategoryProjection.observeName(this, saved.get(), key)) {
                StartupTrace.row("category-decision", key, visible);
            }
            return visible;
        }
        *///?}
    }

    @Pseudo
    @Mixin(targets = "net.mezzdev.config.sorting.SortingConfig", remap = false)
    public abstract static class Profile {
        @Inject(method = "getSortingSnapshot" + CategoryVisibilityContract.SNAPSHOT,
            at = @At(value = "FIELD", opcode = Opcodes.PUTFIELD, target = CategoryVisibilityContract.WRITE),
            require = 1, allow = 1)
        private void jet$rebuilt(CallbackInfoReturnable<?> ci) {
            CategoryProjection.snapshotBuilt(this);
        }
    }
}

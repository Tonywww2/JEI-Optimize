package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import com.tonywww.jeioptimize.core.diagnostics.client.StageCosts;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;
import com.tonywww.jeioptimize.platform.jei.selection.RecipeTraceContract;
import com.tonywww.jeioptimize.platform.jei.selection.DirectSupplierContract;
import com.tonywww.jeioptimize.platform.recipe.client.SupplierEvidence;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/** Only installed in explicit diagnostic runs. No second category/extension call. */
public final class RecipeCostMixin {
    private RecipeCostMixin() {}

    @Pseudo
    @Mixin(targets = "mezz.jei.library.util.IngredientSupplierHelper", remap = false)
    public abstract static class Layout {
        @WrapOperation(method = {RecipeTraceContract.OLD_HELPER, RecipeTraceContract.API_HELPER,
            RecipeTraceContract.TYPED_HELPER, DirectSupplierContract.SUPPLIER}, at = @At(value = "INVOKE",
            target = "Lmezz/jei/api/recipe/category/IRecipeCategory;setRecipe(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;Ljava/lang/Object;Lmezz/jei/api/recipe/IFocusGroup;)V"),
            require = 1, allow = 1)
        private static void jet$layout(IRecipeCategory<?> category, IRecipeLayoutBuilder layout, Object recipe,
                                       IFocusGroup focus, Operation<Void> original) {
            int token = StageCosts.start(StageCosts.Part.LAYOUT);
            try {
                original.call(category, layout, recipe, focus);
            } catch (RuntimeException | LinkageError error) {
                if (StartupTrace.ENABLED) StartupTrace.row("error", "layout", category.getClass().getName(), error.getClass().getName());
                throw error;
            } finally {
                StageCosts.end(token);
            }
        }

        @Inject(method = {RecipeTraceContract.OLD_HELPER, RecipeTraceContract.API_HELPER,
            RecipeTraceContract.TYPED_HELPER, DirectSupplierContract.SUPPLIER}, at = @At("HEAD"), require = 0, remap = false)
        private static void jet$supplierStart(CallbackInfoReturnable<?> ci, @Share("jetSUPPLIER") LocalIntRef token) {
            token.set(StageCosts.start(StageCosts.Part.SUPPLIER));
        }

        @Inject(method = {RecipeTraceContract.OLD_HELPER, RecipeTraceContract.API_HELPER,
            RecipeTraceContract.TYPED_HELPER, DirectSupplierContract.SUPPLIER}, at = @At("RETURN"), require = 0, remap = false)
        private static void jet$supplierEnd(CallbackInfoReturnable<?> ci, @Share("jetSUPPLIER") LocalIntRef token) {
            StageCosts.end(token.get());
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.gui.recipes.supplier.builder.IngredientSupplierBuilder", remap = false)
    public abstract static class Build {
        @Inject(method = {RecipeTraceContract.OLD_BUILD, RecipeTraceContract.API_BUILD,
            RecipeTraceContract.TYPED_BUILD}, at = @At("HEAD"), require = 0, remap = false)
        private void jet$buildStart(CallbackInfoReturnable<?> ci, @Share("jetBUILD") LocalIntRef token) {
            token.set(StageCosts.start(StageCosts.Part.BUILD));
        }

        @Inject(method = {RecipeTraceContract.OLD_BUILD, RecipeTraceContract.API_BUILD,
            RecipeTraceContract.TYPED_BUILD}, at = @At("RETURN"), require = 0, remap = false)
        private void jet$buildEnd(CallbackInfoReturnable<?> ci, @Share("jetBUILD") LocalIntRef token) {
            StageCosts.end(token.get());
        }

        @Inject(method = "addInvisibleIngredients", at = @At("RETURN"), require = 0)
        private void jet$invisible(CallbackInfoReturnable<?> ci) {
            if (!StartupTrace.ENABLED) return;
            var trace = StartupTrace.currentRecipe();
            if (trace != null) trace.hideSlot(ci.getReturnValue());
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.gui.recipes.supplier.builder.IngredientSupplierBuilder", remap = false)
    public abstract static class LegacySlots {
        @Shadow @Final private Map<?, ?> ingredientSlotBuilders;

        @Inject(method = {RecipeTraceContract.OLD_BUILD, RecipeTraceContract.API_BUILD,
            RecipeTraceContract.TYPED_BUILD}, at = @At("HEAD"), require = 1, allow = 1)
        private void jet$slots(CallbackInfoReturnable<?> ci) {
            SupplierEvidence.capture(ingredientSlotBuilders, List.of());
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.gui.recipes.supplier.builder.IngredientSupplierBuilder", remap = false)
    public abstract static class Slots {
        @Shadow @Final private Map<?, ?> ingredientSlotBuilders;
        @Shadow @Final private List<List<?>> focusLinkedSlots;

        @Inject(method = {RecipeTraceContract.OLD_BUILD, RecipeTraceContract.API_BUILD,
            RecipeTraceContract.TYPED_BUILD}, at = @At("HEAD"), require = 1, allow = 1)
        private void jet$slots(CallbackInfoReturnable<?> ci) {
            SupplierEvidence.capture(ingredientSlotBuilders, focusLinkedSlots);
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.recipes.collect.RecipeMap", remap = false)
    public abstract static class Uids {
        @Inject(method = "getIngredientUid(Lmezz/jei/api/ingredients/ITypedIngredient;)Ljava/lang/Object;", at = @At("HEAD"), require = 0, remap = false)
        private void jet$uidStart(CallbackInfoReturnable<?> ci, @Share("jetUID") LocalIntRef token) {
            token.set(StageCosts.start(StageCosts.Part.UID));
        }

        @Inject(method = "getIngredientUid(Lmezz/jei/api/ingredients/ITypedIngredient;)Ljava/lang/Object;", at = @At("RETURN"), require = 0, remap = false)
        private void jet$uidEnd(CallbackInfoReturnable<?> ci, @Share("jetUID") LocalIntRef token) {
            StageCosts.end(token.get());
        }

        @WrapOperation(method = "addRecipe", at = @At(value = "INVOKE", target = "Ljava/util/Set;add(Ljava/lang/Object;)Z"),
            require = 0)
        private boolean jet$unique(Set<?> keys, Object uid, Operation<Boolean> original) {
            int token = StageCosts.start(StageCosts.Part.UNIQUE);
            try {
                return original.call(keys, uid);
            } finally {
                StageCosts.end(token);
            }
        }
    }

    @Pseudo
    //? if >=26.1 {
    /*@Mixin(targets = "mezz.jei.library.recipes.collect.RecipeIngredientRoleMap", remap = false)
    *///?} else {
    @Mixin(targets = "mezz.jei.library.recipes.collect.RecipeMap", remap = false)
    //?}
    public abstract static class Typed {
        @Shadow @Final private RecipeIngredientRole role;

        @Inject(method = "addRecipe*", at = @At("HEAD"), require = 0)
        private void jet$role(CallbackInfo ci) {
            if (StartupTrace.ENABLED) StartupTrace.role(role.name());
        }

        @WrapOperation(method = "addRecipeIngredient", at = @At(value = "INVOKE",
            target = "Lmezz/jei/library/recipes/collect/IngredientUidIndex;computeExactIfAbsent(Lmezz/jei/api/ingredients/IIngredientType;Ljava/lang/Object;Ljava/util/function/Supplier;)Ljava/lang/Object;"),
            require = 1, allow = 1)
        private Object jet$exact(@Coerce Object index, IIngredientType<?> type, Object uid,
                                        Supplier<?> factory, Operation<Object> original) {
            if (StartupTrace.ENABLED) StartupTrace.indexKey(false, type, uid);
            int token = StageCosts.start(StageCosts.Part.UNIQUE);
            try {
                return original.call(index, type, uid, factory);
            } finally {
                StageCosts.end(token);
            }
        }

        @WrapOperation(method = "addRecipeIngredient", at = @At(value = "INVOKE",
            target = "Lmezz/jei/library/recipes/collect/IngredientUidIndex;computeGroupingIfAbsent(Lmezz/jei/api/ingredients/IIngredientType;Ljava/lang/Object;Ljava/util/function/Supplier;)Ljava/lang/Object;"),
            require = 0, allow = 1)
        private Object jet$grouping(@Coerce Object index, IIngredientType<?> type, Object uid,
                                        Supplier<?> factory, Operation<Object> original) {
            if (StartupTrace.ENABLED) StartupTrace.indexKey(true, type, uid);
            int token = StageCosts.start(StageCosts.Part.UNIQUE);
            try {
                return original.call(index, type, uid, factory);
            } finally {
                StageCosts.end(token);
            }
        }
        //? if >=26.1 {
        /*@WrapOperation(method = "addRecipeIngredient", at = @At(value = "INVOKE",
            target = "Lmezz/jei/api/ingredients/IIngredientHelper;getUid(Lmezz/jei/api/ingredients/ITypedIngredient;Lmezz/jei/api/ingredients/subtypes/UidContext;)Ljava/lang/Object;"),
            require = 0, allow = 1)
        private Object jet$getUid(@Coerce Object helper, @Coerce Object typed, @Coerce Object context, Operation<Object> original) {
            int token = StageCosts.start(StageCosts.Part.UID);
            try {
                return original.call(helper, typed, context);
            } finally {
                StageCosts.end(token);
            }
        }

        @WrapOperation(method = "addRecipeIngredient", at = @At(value = "INVOKE",
            target = "Lmezz/jei/api/ingredients/IIngredientHelper;getGroupingUid(Lmezz/jei/api/ingredients/ITypedIngredient;)Ljava/lang/Object;"),
            require = 0, allow = 1)
        private Object jet$getGroupingUid(@Coerce Object helper, @Coerce Object typed, Operation<Object> original) {
            int token = StageCosts.start(StageCosts.Part.UID);
            try {
                return original.call(helper, typed);
            } finally {
                StageCosts.end(token);
            }
        }
        *///?}
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.recipes.collect.RecipeIngredientTable", remap = false)
    public abstract static class Writes {
        @Inject(method = {"add" + RecipeTraceContract.WRITE, "addExact" + RecipeTraceContract.EXACT_WRITE,
            "addExact" + RecipeTraceContract.MODERN_WRITE, "addGrouping" + RecipeTraceContract.MODERN_WRITE}, at = @At("HEAD"), require = 0, remap = false)
        private void jet$writeStart(CallbackInfo ci, @Share("jetWRITE") LocalIntRef token) {
            token.set(StageCosts.start(StageCosts.Part.WRITE));
        }

        @Inject(method = {"add" + RecipeTraceContract.WRITE, "addExact" + RecipeTraceContract.EXACT_WRITE,
            "addExact" + RecipeTraceContract.MODERN_WRITE, "addGrouping" + RecipeTraceContract.MODERN_WRITE}, at = @At("RETURN"), require = 0, remap = false)
        private void jet$writeEnd(CallbackInfo ci, @Share("jetWRITE") LocalIntRef token) {
            StageCosts.end(token.get());
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.recipes.collect.RecipeIngredientTable", remap = false)
    public abstract static class Exact {
        @Inject(method = "get" + RecipeTraceContract.READ_EXACT, at = @At("HEAD"), require = 1)
        private void jet$readStart(mezz.jei.api.recipe.RecipeType<?> category, IIngredientType<?> type,
                              Object exact, CallbackInfoReturnable<List<?>> ci,
            @Share("jetread") LocalRef<java.util.function.Consumer<List<?>>> saved) {
            saved.set(result -> StartupTrace.typedLookup(category.getUid().toString(), type, exact, null, result, false));
        }

        @Inject(method = "get" + RecipeTraceContract.READ_EXACT, at = @At("RETURN"), require = 1)
        private void jet$read(CallbackInfoReturnable<List<?>> ci, @Share("jetread") LocalRef<java.util.function.Consumer<List<?>>> saved) {
            saved.get().accept(ci.getReturnValue());
        }

        @Inject(method = "addExact" + RecipeTraceContract.EXACT_WRITE, at = @At("HEAD"), require = 1)
        private void jet$postExactStart(Object recipe, mezz.jei.api.recipe.RecipeType<?> category,
                                   IIngredientType<?> type, Object uid, CallbackInfo ci,
            @Share("jetpostExact") LocalRef<Runnable> saved) {
            saved.set(() -> StartupTrace.posting(false, type, uid));
        }

        @Inject(method = "addExact" + RecipeTraceContract.EXACT_WRITE, at = @At("RETURN"), require = 1)
        private void jet$postExact(CallbackInfo ci, @Share("jetpostExact") LocalRef<Runnable> saved) {
            saved.get().run();
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.recipes.collect.RecipeIngredientTable", remap = false)
    public abstract static class Grouped {
        @Inject(method = "get" + RecipeTraceContract.READ_GROUPED, at = @At("HEAD"), require = 1)
        private void jet$readStart(mezz.jei.api.recipe.RecipeType<?> category, IIngredientType<?> type,
                              Object exact, Object grouping, CallbackInfoReturnable<List<?>> ci,
            @Share("jetread") LocalRef<java.util.function.Consumer<List<?>>> saved) {
            saved.set(result -> StartupTrace.typedLookup(category.getUid().toString(), type, exact, grouping, result, true));
        }

        @Inject(method = "get" + RecipeTraceContract.READ_GROUPED, at = @At("RETURN"), require = 1)
        private void jet$read(CallbackInfoReturnable<List<?>> ci, @Share("jetread") LocalRef<java.util.function.Consumer<List<?>>> saved) {
            saved.get().accept(ci.getReturnValue());
        }

        @Inject(method = "addExact" + RecipeTraceContract.MODERN_WRITE, at = @At("HEAD"), require = 1)
        private void jet$postExactStart(Object recipe, mezz.jei.api.recipe.RecipeType<?> category,
                                   IIngredientType<?> type, Object uid, CallbackInfo ci,
            @Share("jetpostExact") LocalRef<Runnable> saved) {
            saved.set(() -> StartupTrace.posting(false, type, uid));
        }

        @Inject(method = "addExact" + RecipeTraceContract.MODERN_WRITE, at = @At("RETURN"), require = 1)
        private void jet$postExact(CallbackInfo ci, @Share("jetpostExact") LocalRef<Runnable> saved) {
            saved.get().run();
        }

        @Inject(method = "addGrouping" + RecipeTraceContract.MODERN_WRITE, at = @At("HEAD"), require = 1)
        private void jet$postGroupingStart(Object recipe, mezz.jei.api.recipe.RecipeType<?> category,
                                   IIngredientType<?> type, Object uid, CallbackInfo ci,
            @Share("jetpostGrouping") LocalRef<Runnable> saved) {
            saved.set(() -> StartupTrace.posting(true, type, uid));
        }

        @Inject(method = "addGrouping" + RecipeTraceContract.MODERN_WRITE, at = @At("RETURN"), require = 1)
        private void jet$postGrouping(CallbackInfo ci, @Share("jetpostGrouping") LocalRef<Runnable> saved) {
            saved.get().run();
        }
    }
}

package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.recipe.TemporaryRecipeUids;
import com.tonywww.jeioptimize.platform.jei.selection.TemporaryRecipeUidContract;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import java.util.Map;
import java.util.function.Function;

/** Only the local recipe/role deduplication index is marked. Persistent maps keep their own rows. */
public final class TemporaryRecipeUidsMixin {
    private TemporaryRecipeUidsMixin() {}

    @Pseudo
    @Mixin(targets = TemporaryRecipeUidContract.ROLE, remap = false)
    public abstract static class Role {
        // Mark once per role. If another transformer changed the locals, keep JEI's original table.
        @Inject(method = "addRecipe" + TemporaryRecipeUidContract.RECIPE,
            at = @At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;"),
            locals = LocalCapture.CAPTURE_FAILSOFT, remap = false, require = 0, allow = 1)
        private void jet$markScratch(@Coerce Object type, Object recipe, @Coerce Object supplier,
                                     CallbackInfo ci, @Coerce Object index) {
            if (index instanceof TemporaryRecipeUids.Index scratch) {
                scratch.jet$temporaryRecipeUids();
            }
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.library.recipes.collect.IngredientUidIndex", remap = false)
    public abstract static class Index implements TemporaryRecipeUids.Index {
        @Unique private boolean jet$temporary;

        @Override public void jet$temporaryRecipeUids() {
            jet$temporary = true;
        }

        @ModifyArg(method = "getOrCreateRow" + TemporaryRecipeUidContract.ROW,
            at = @At(value = "INVOKE", target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;"),
            index = 1, remap = false, require = 1, allow = 1)
        private Function<Object, Map<Object, Object>> jet$createRow(Function<Object, Map<Object, Object>> original) {
            return jet$temporary ? TemporaryRecipeUids.FACTORY : original;
        }
    }

    /** The original supplier and both native map operations remain in place. */
    @Pseudo
    @Mixin(targets = "mezz.jei.library.recipes.collect.MatchBuckets", remap = false)
    public abstract static class Bucket {
        @Shadow @Final private Object exact;
        @Shadow @Final private Object grouping;
        @Unique private static final TemporaryRecipeUids.BooleanBuckets jet$booleans =
            new TemporaryRecipeUids.BooleanBuckets();

        @Inject(method = "<init>(Ljava/lang/Object;Ljava/lang/Object;)V", at = @At("RETURN"),
            remap = false, require = 1, allow = 1)
        private void jet$record(Object exactValue, Object groupingValue, CallbackInfo ci) {
            // JEI creates EMPTY from <clinit> before the added static fields are initialized.
            if (jet$booleans != null) jet$booleans.observe(this, exactValue, groupingValue);
        }

        @Inject(method = "withExact" + TemporaryRecipeUidContract.WITH, at = @At("HEAD"),
            remap = false, cancellable = true, require = 1, allow = 1)
        private void jet$exact(Object value, CallbackInfoReturnable<Object> ci) {
            Object cached = jet$booleans.find(value, grouping);
            if (cached != null) ci.setReturnValue(cached);
        }

        @Inject(method = "withGrouping" + TemporaryRecipeUidContract.WITH, at = @At("HEAD"),
            remap = false, cancellable = true, require = 1, allow = 1)
        private void jet$grouping(Object value, CallbackInfoReturnable<Object> ci) {
            Object cached = jet$booleans.find(exact, value);
            if (cached != null) ci.setReturnValue(cached);
        }
    }
}

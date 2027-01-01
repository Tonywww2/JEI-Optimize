package com.tonywww.jeioptimize.platform.mixin.compat.nuclearcraft;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.platform.compat.nuclearcraft.IsotopeNames;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "igentuman.nc.compat.jei.JEIPlugin", remap = false)
public abstract class IsotopeRuntimeMixin {
    @Shadow @Final private static String[] ISOTOPE_VARIANT_SUFFIXES;

    @WrapOperation(
        method = "hideFuelAndIsotopeVariants(Lmezz/jei/api/runtime/IJeiRuntime;)V",
        at = @At(value = "INVOKE", target = "Ligentuman/nc/compat/jei/JEIPlugin;isKnownIsotopeFluid(Ljava/lang/String;)Z"),
        require = 1, allow = 1
    )
    private boolean jet$isotopeLookup(String name, Operation<Boolean> original,
                                      @Share("isotopes") LocalRef<IsotopeNames> captured) throws Throwable {
        if (name == null || !JeiOptFeatureFlags.enabled()) {
            return original.call(name);
        }
        IsotopeNames names = IsotopeNames.current(captured.get(), ISOTOPE_VARIANT_SUFFIXES);
        if (names == null) {
            return original.call(name);
        }
        captured.set(names);
        return names.contains(name);
    }
}

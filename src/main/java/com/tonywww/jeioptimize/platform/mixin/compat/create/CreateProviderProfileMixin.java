package com.tonywww.jeioptimize.platform.mixin.compat.create;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.simibubi.create.compat.jei.category.CreateRecipeCategory", remap = false)
public abstract class CreateProviderProfileMixin {
    @WrapOperation(method = "registerRecipes(Lmezz/jei/api/registration/IRecipeRegistration;)V",
        at = @At(value = "INVOKE", target = "Ljava/util/function/Supplier;get()Ljava/lang/Object;"), require = 1, allow = 1)
    private Object jet$generator(java.util.function.Supplier<?> source, Operation<Object> original) {
        try (var phase = StartupProfile.phase("create-generator")) {
            Object result = original.call(source);
            if (phase != null) {
                phase.detail = getClass().getName();
                phase.count = result instanceof java.util.List<?> list ? list.size() : -1;
            }
            return result;
        }
    }
}

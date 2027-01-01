package com.tonywww.jeioptimize.platform.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.platform.jei.client.ClientPluginStages;
import mezz.jei.api.IModPlugin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Consumer;

@Pseudo
@Mixin(targets = "mezz.jei.library.load.PluginLoader", remap = false)
public abstract class CategoryDispatchMixin {
    @WrapOperation(method = "createRecipeCategories", at = @At(value = "INVOKE",
        target = "Lmezz/jei/library/load/PluginCaller;callOnPlugins(Ljava/lang/String;Ljava/util/List;Ljava/util/function/Consumer;)V"),
        require = 0)
    private static void jeiopt$categories(String title, List<IModPlugin> plugins, Consumer<IModPlugin> callback,
                                          Operation<Void> original) {
        ClientPluginStages.categories(title, plugins, callback, group -> original.call(title, group, callback));
    }
}

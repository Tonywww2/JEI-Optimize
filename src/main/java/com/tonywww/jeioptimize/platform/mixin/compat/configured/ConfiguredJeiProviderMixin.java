package com.tonywww.jeioptimize.platform.mixin.compat.configured;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
//? if forge {
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.tonywww.jeioptimize.compat.configured.client.ConfiguredJeiFiles;
import mezz.jei.api.runtime.config.IJeiConfigFile;
import org.spongepowered.asm.mixin.injection.At;

import java.util.stream.Stream;
//?}

@Pseudo
@Mixin(targets = "com.mrcrayfish.configured.impl.jei.JeiConfigProvider", remap = false)
public abstract class ConfiguredJeiProviderMixin {
    //? if forge {
    @ModifyExpressionValue(method = "getConfigurationsForMod(Lcom/mrcrayfish/configured/api/ModContext;)Ljava/util/Set;",
        at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;flatMap(Ljava/util/function/Function;)Ljava/util/stream/Stream;"),
        require = 1, allow = 1)
    private Stream<IJeiConfigFile> jeiopt$onlyLocalFiles(Stream<IJeiConfigFile> files) {
        return files.filter(file -> ConfiguredJeiFiles.hasLocalPath(file, file::getPath));
    }
    //?}
}

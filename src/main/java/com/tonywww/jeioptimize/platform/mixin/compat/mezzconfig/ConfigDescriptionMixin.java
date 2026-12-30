package com.tonywww.jeioptimize.platform.mixin.compat.mezzconfig;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.core.index.client.IndexBatchContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Reuse only a completed diagnostic string. Both schema getters and every reservation still run. */
@Pseudo
@Mixin(targets = "net.mezzdev.config.file.ConfigManager", remap = false)
public abstract class ConfigDescriptionMixin {
    @WrapOperation(method = "getSchemaDescription(Lnet/mezzdev/config/schema/ConfigSchema;)Ljava/lang/String;",
        at = @At(value = "INVOKE", target = "Ljava/lang/String;formatted([Ljava/lang/Object;)Ljava/lang/String;"),
        require = 1, allow = 1)
    private static String jeiopt$describeSchema(String format, Object[] args, Operation<String> original) {
        IndexBatchContext batch = IndexBatchContext.current();
        if (batch == null || !"a %s config schema for mod '%s'".equals(format)
            || args.length != 2 || !(args[0] instanceof String type) || !(args[1] instanceof String mod)) {
            return original.call(format, args);
        }
        String description = batch.description(type, mod);
        if (description == null) {
            description = original.call(format, args);
            batch.rememberDescription(type, mod, description);
        }
        return description;
    }
}

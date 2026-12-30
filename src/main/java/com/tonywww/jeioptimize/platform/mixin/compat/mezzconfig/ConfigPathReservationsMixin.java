package com.tonywww.jeioptimize.platform.mixin.compat.mezzconfig;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.tonywww.jeioptimize.core.index.client.IndexBatchContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.nio.file.Path;

/** Keep MezzConfig's path resolution, owner checks, conflicts and notifications intact. */
@Pseudo
@Mixin(targets = "net.mezzdev.config.file.ConfigPathReservations", remap = false)
public abstract class ConfigPathReservationsMixin {
    @WrapOperation(
        method = "replace(Ljava/lang/Object;Ljava/lang/String;Ljava/util/Collection;)V",
        at = @At(value = "INVOKE", target = "Ljava/nio/file/Path;normalize()Ljava/nio/file/Path;"),
        require = 0
    )
    private Path jeiopt$normalizeReservation(Path path, Operation<Path> original) {
        IndexBatchContext batch = IndexBatchContext.current(path);
        if (batch == null) {
            return original.call(path);
        }
        Path normalized = batch.lookup(path);
        if (normalized == null) {
            normalized = original.call(path);
            batch.remember(path, normalized);
        }
        return normalized;
    }
}

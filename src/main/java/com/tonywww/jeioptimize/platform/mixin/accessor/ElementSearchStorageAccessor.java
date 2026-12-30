package com.tonywww.jeioptimize.platform.mixin.accessor;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

/**
 * Exposes the per-index searchables of a JEI {@code ElementSearch}, so the direct budgeted filter can
 * flush each storage's queued index. Applied together with
 * {@link com.tonywww.jeioptimize.platform.mixin.IngredientFilterDirectSearchMixin}.
 */
@Pseudo
@Mixin(targets = "mezz.jei.gui.search.ElementSearch", remap = false)
public interface ElementSearchStorageAccessor {
    @Accessor("prefixedSearchables")
    Map<Object, Object> jeiopt$prefixedSearchables();
}

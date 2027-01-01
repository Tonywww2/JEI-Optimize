package com.tonywww.jeioptimize.platform.mixin.compat.kubejs;

import com.tonywww.jeioptimize.platform.compat.kubejs.KubeJsHideIndex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;

@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.holder.RegExHolderSet", remap = false)
public abstract class RegexHolderSetMixin implements KubeJsHideIndex.ResolvedRegex { }

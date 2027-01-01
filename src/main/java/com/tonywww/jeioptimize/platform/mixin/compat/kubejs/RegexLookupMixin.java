package com.tonywww.jeioptimize.platform.mixin.compat.kubejs;

import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.platform.compat.kubejs.ItemIdPattern;
import com.tonywww.jeioptimize.platform.diagnostics.client.JeiPluginCallContext;
import net.minecraft.core.Holder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.function.Predicate;
import java.util.regex.Pattern;

/** Keep the original lookup, encounter order, contents cache, and every possible positive test. */
@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.holder.RegExHolderSet", remap = false)
public abstract class RegexLookupMixin {
    //? if >=26.1 {
    /*@Shadow @Final private Pattern pattern;

    @ModifyArg(method = "contents()Ljava/util/List;", at = @At(value = "INVOKE",
        target = "Ljava/util/stream/Stream;filter(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;"),
        index = 0, require = 0, allow = 1)
    private Predicate<Holder.Reference<?>> jet$rejectUnrelatedIds(Predicate<Holder.Reference<?>> test) {
        var context = JeiPluginCallContext.currentCall().orElse(null);
        if (context == null || !"Sending Runtime".equals(context.phase())
            || !"dev.latvian.mods.kubejs.integration.jei.KubeJSJEIPlugin".equals(context.pluginClass())
            || !JeiOptFeatureFlags.enabled() || !test.getClass().isHidden()
            || !test.getClass().isSynthetic() || test.getClass().getNestHost() != getClass()) {
            return test;
        }
        ItemIdPattern rule = ItemIdPattern.parse(pattern);
        if (rule == null) return test;
        return holder -> {
            var id = holder.key().identifier();
            return rule.possible(id.getNamespace(), id.getPath()) && test.test(holder);
        };
    }
    *///?}
}

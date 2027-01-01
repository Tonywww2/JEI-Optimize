package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.platform.index.client.OverlappedSearchText;
import mezz.jei.api.helpers.IModIdHelper;
import mezz.jei.common.config.IIngredientFilterConfig;
import mezz.jei.gui.ingredients.IListElementInfo;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Keep all configuration, alias, ingredient and renderer callbacks in JEI. */
public final class OverlappedTextMixin {
    private OverlappedTextMixin() {}

    @Pseudo
    @Mixin(targets = "mezz.jei.gui.ingredients.ListElementInfo", remap = false)
    public abstract static class Words {
        @Redirect(method = "addSplitStrings(Ljava/util/Set;Ljava/lang/String;)V",
            at = @At(value = "INVOKE", target = "Ljava/util/regex/Pattern;split(Ljava/lang/CharSequence;)[Ljava/lang/String;"),
            remap = false, require = 0)
        private static String[] jeiopt$split(Pattern pattern, CharSequence input) {
            return OverlappedSearchText.words(pattern, input);
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.common.util.Translator", remap = false)
    public abstract static class DisplayNames {
        // Always ask JEI for the current locale. The item helper and formatting run at their normal time.
        @Redirect(method = "toLowercaseWithLocale(Ljava/lang/String;)Ljava/lang/String;",
            at = @At(value = "INVOKE", target = "Ljava/lang/String;toLowerCase(Ljava/util/Locale;)Ljava/lang/String;"),
            remap = false, require = 0)
        private static String jeiopt$displayName(String name, Locale locale) {
            return OverlappedSearchText.lowercase(name, locale);
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.gui.search.ElementPrefixParser", remap = false)
    public abstract static class Parser {
        @Redirect(
            method = "lambda$new$6(Lmezz/jei/gui/ingredients/IListElementInfo;)Ljava/util/Collection;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/resources/ResourceLocation;toString()Ljava/lang/String;"),
            require = 0
        )
        private static String jeiopt$registryKeyText(ResourceLocation key) {
            return OverlappedSearchText.registryKeyText(key);
        }

        @Inject(method = "getShortModNames(Ljava/lang/String;)Ljava/util/List;", at = @At("HEAD"),
            cancellable = true, require = 0)
        private static void jeiopt$shortNames(String name, CallbackInfoReturnable<List<String>> callback) {
            var prepared = OverlappedSearchText.abbreviations(name);
            if (prepared != null) {
                callback.setReturnValue(prepared);
            }
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.gui.search.ElementPrefixParser", remap = false)
    public abstract static class ParserNames {
        @Inject(
            method = "lambda$new$1(Lmezz/jei/common/config/IIngredientFilterConfig;Lmezz/jei/gui/ingredients/IListElementInfo;)Ljava/util/Collection;",
            at = @At(value = "INVOKE", target = "Ljava/util/Set;iterator()Ljava/util/Iterator;"),
            locals = LocalCapture.CAPTURE_FAILSOFT, cancellable = true, require = 0
        )
        private static void jeiopt$names(IIngredientFilterConfig config, IListElementInfo<?> info,
            CallbackInfoReturnable<Collection<String>> callback, @Coerce Set<String> names, @Coerce Set<String> result) {
            if (OverlappedSearchText.normalizeNames(names, result, Locale.getDefault())) {
                callback.setReturnValue(result);
            }
        }

        @Inject(
            method = "lambda$new$1(Lmezz/jei/common/config/IIngredientFilterConfig;Lmezz/jei/api/helpers/IModIdHelper;Lmezz/jei/gui/ingredients/IListElementInfo;)Ljava/util/Collection;",
            at = @At(value = "INVOKE", target = "Ljava/util/Set;iterator()Ljava/util/Iterator;"),
            locals = LocalCapture.CAPTURE_FAILSOFT, cancellable = true, require = 0
        )
        private static void jeiopt$namesWithAliases(IIngredientFilterConfig config, IModIdHelper helper,
            IListElementInfo<?> info, CallbackInfoReturnable<Collection<String>> callback,
            @Coerce Set<String> names, @Coerce Set<String> result) {
            if (OverlappedSearchText.normalizeNames(names, result, Locale.getDefault())) {
                callback.setReturnValue(result);
            }
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.gui.ingredients.ListElementInfo", remap = false)
    public abstract static class InfoNames {
        @Inject(
            method = "getModNames(Lmezz/jei/common/config/IIngredientFilterConfig;)Ljava/util/Collection;",
            at = @At(value = "INVOKE", target = "Ljava/util/Set;iterator()Ljava/util/Iterator;"),
            locals = LocalCapture.CAPTURE_FAILSOFT, cancellable = true, require = 0
        )
        private void jeiopt$names(IIngredientFilterConfig config, CallbackInfoReturnable<Collection<String>> callback,
            @Coerce Set<String> names, @Coerce Set<String> result) {
            if (OverlappedSearchText.normalizeNames(names, result, Locale.ROOT)) {
                callback.setReturnValue(result);
            }
        }
    }

    @Pseudo
    @Mixin(targets = "mezz.jei.gui.ingredients.ListElementInfo", remap = false)
    public abstract static class Info {
        @Inject(method = "getShortModNames(Ljava/lang/String;)Ljava/util/List;", at = @At("HEAD"),
            cancellable = true, require = 0)
        private static void jeiopt$shortNames(String name, CallbackInfoReturnable<List<String>> callback) {
            var prepared = OverlappedSearchText.abbreviations(name);
            if (prepared != null) {
                callback.setReturnValue(prepared);
            }
        }

        @Redirect(
            method = "getTooltipStrings(Lmezz/jei/common/config/IIngredientFilterConfig;Lmezz/jei/api/runtime/IIngredientManager;)Ljava/util/Set;",
            at = @At(value = "INVOKE", target = "Ljava/lang/String;toLowerCase(Ljava/util/Locale;)Ljava/lang/String;"),
            require = 0
        )
        private String jeiopt$tooltipExclusion(String name, Locale locale) {
            return OverlappedSearchText.tooltipExclusion(name, locale);
        }
    }
}

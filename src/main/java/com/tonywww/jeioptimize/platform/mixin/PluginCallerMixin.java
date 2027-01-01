package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.diagnostics.client.RecipeWork;
import com.tonywww.jeioptimize.compat.sfm.client.SfmFallingAnvilCache;
import com.tonywww.jeioptimize.compat.sfm.client.SfmFallingAnvilRepresentativeLimiter;
import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import com.tonywww.jeioptimize.core.config.JeiMainThreadPluginPolicy;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.publication.client.JeiOptFilterBootstrap;
import com.tonywww.jeioptimize.core.recipe.JeiRecipeGenerationLimiter;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.diagnostics.client.JeiOptDiagnostics;
import com.tonywww.jeioptimize.platform.diagnostics.client.JeiPluginCallContext;
import com.tonywww.jeioptimize.platform.jei.client.ParallelRecipePlugins;
import com.tonywww.jeioptimize.platform.jei.client.ClientPluginStages;
import com.tonywww.jeioptimize.platform.runtime.client.JeiOptTextMeasurement;
import mezz.jei.api.IModPlugin;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.function.Consumer;

@Pseudo
@Mixin(targets = "mezz.jei.library.load.PluginCaller", remap = false)
public abstract class PluginCallerMixin {
    private static final String ALI_PLUGIN_CLASS = "com.yanny.ali.jei.compatibility.JeiCompatibility";
    private static final String JEI_FORGE_GUI_PLUGIN = "jei:forge_gui";
    private static final String JEI_NEOFORGE_GUI_PLUGIN = "jei:neoforge_gui";
    private static final String REGISTERING_RUNTIME = "Registering Runtime";
    private static final String REGISTERING_RECIPES = "Registering recipes";

    // EMI/JEMI filters the call site before invoking this wrapped callback.
    @ModifyVariable(
        method = "callOnPlugins(Ljava/lang/String;Ljava/util/List;Ljava/util/function/Consumer;)V",
        at = @At("HEAD"),
        argsOnly = true,
        ordinal = 0,
        require = 1
    )
    private static Consumer<IModPlugin> jeiOptimize$wrapPluginCall(
        Consumer<IModPlugin> callback,
        String title,
        List<IModPlugin> plugins
    ) {
        if ("Registering extra ingredients".equals(title) && JeiOptExecutors.isJeiStartThread()
            && !Boolean.getBoolean("jet.disableEarlySearchPreparation")) {
            // Only registry keys and translations are read. No JEI plugin or live item is invoked.
            com.tonywww.jeioptimize.platform.index.client.OverlappedSearchText.begin();
        }
        if (REGISTERING_RECIPES.equals(title) && JeiOptExecutors.isJeiStartThread()) {
            com.tonywww.jeioptimize.platform.index.client.OverlappedSearchText.begin();
            var allowed = JeiOptFeatureFlags.parallelRecipePlugins();
            if (!allowed.isEmpty()) {
                var recipes = ParallelRecipePlugins.wrap(plugins, callback, allowed,
                    (uid, type) -> jeiOptimize$requiresMainThread(title, uid, type),
                    PluginCallerMixin::jeiOptimize$clearPluginState);
                return plugin -> jeiOptimize$timePluginCall(recipes, plugin, title);
            }
        }
        return plugin -> jeiOptimize$timePluginCall(callback, plugin, title);
    }

    // Keep the index ready before the next plugin, but don't charge client-tick work to the GUI plugin.
    @Inject(
        method = "callOnPlugins(Ljava/lang/String;Ljava/util/List;Ljava/util/function/Consumer;)V",
        at = @At(value = "INVOKE", target = "Lmezz/jei/library/load/PluginCallerTimer;end()V", shift = At.Shift.AFTER),
        require = 0
    )
    private static void jeiOptimize$awaitFilterAfterTimer(CallbackInfo ci) {
        if (JeiOptCompatibilityState.isPluginTimerEndSupported()) {
            JeiOptFilterBootstrap.awaitNewBuilds();
        }
    }

    private static void jeiOptimize$timePluginCall(
        Consumer<IModPlugin> consumer,
        IModPlugin modPlugin,
        String title
    ) {
        JeiOptExecutors.checkJeiStartActive();
        String pluginClass = modPlugin.getClass().getName();
        boolean isAliPlugin = ALI_PLUGIN_CLASS.equals(pluginClass);
        ResourceLocation id = jeiOptimize$safePluginUid(modPlugin);
        String pluginUid = id == null ? null : id.toString();
        var context = new JeiPluginCallContext.ActivePluginCall(title, id, pluginClass);
        boolean requiresMainThread = jeiOptimize$requiresMainThread(title, pluginUid, pluginClass);
        Runnable pluginCall = () -> {
            try (var phase = StartupProfile.phase("registration")) {
                if (phase != null) {
                    phase.detail = title + " / " + pluginClass;
                }
                JeiOptDiagnostics.callPluginWithTiming(title, context.pluginUid(), () ->
                    RecipeWork.runPlugin(context, () -> consumer.accept(modPlugin)));
            } finally {
                jeiOptimize$clearPluginState();
            }
        };
        try {
            if (JeiOptExecutors.isJeiStartThread()) {
                if (isAliPlugin && REGISTERING_RECIPES.equals(title)) {
                    ModInfo.LOGGER.info(
                        "JEI Optimize waiting for queued ALI client work before recipe registration");
                    JeiOptClientTickQueue.awaitNextClientTick();
                }
                if (requiresMainThread && !ClientPluginStages.inheritedEmpty(title, modPlugin, consumer)) {
                    try (var handoff = StartupProfile.handoff(StartupProfile.active() ? title + " / " + pluginClass : null)) {
                        JeiOptExecutors.runOnMainThreadAndWait(() -> {
                            if (handoff != null) handoff.beginClient();
                            try {
                                ModInfo.LOGGER.debug(
                                    "JEI Optimize running plugin {} phase '{}' on the client thread",
                                    pluginUid != null ? pluginUid : pluginClass,
                                    title
                                );
                                if ((JEI_FORGE_GUI_PLUGIN.equals(pluginUid) || JEI_NEOFORGE_GUI_PLUGIN.equals(pluginUid))
                                    && REGISTERING_RUNTIME.equals(title)) {
                                    JeiOptFilterBootstrap.runGuiRegistration(pluginCall);
                                } else {
                                    pluginCall.run();
                                }
                            } finally {
                                if (handoff != null) handoff.endClient();
                            }
                        });
                    }
                    // Unknown timer layout: preserve the original barrier inside the callback.
                    if (!JeiOptCompatibilityState.isPluginTimerEndSupported()) {
                        JeiOptFilterBootstrap.awaitNewBuilds();
                    }
                } else {
                    pluginCall.run();
                }
            } else {
                pluginCall.run();
            }
        } finally {
            JeiOptExecutors.checkJeiStartActive();
        }
    }

    private static boolean jeiOptimize$requiresMainThread(String title, String pluginUid, String pluginClass) {
        return ALI_PLUGIN_CLASS.equals(pluginClass)
            || JeiMainThreadPluginPolicy.requiresMainThread(pluginUid, title, JeiOptTextMeasurement::requiresClientThread)
            || JeiOptFeatureFlags.pluginRequiresMainThread(pluginUid);
    }

    private static void jeiOptimize$clearPluginState() {
        JeiRecipeGenerationLimiter.clearAll();
        SfmFallingAnvilCache.abortCapture();
        SfmFallingAnvilRepresentativeLimiter.clear();
    }

    private static ResourceLocation jeiOptimize$safePluginUid(IModPlugin plugin) {
        try {
            return plugin.getPluginUid();
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }
}

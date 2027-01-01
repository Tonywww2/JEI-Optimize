package com.tonywww.jeioptimize.platform.mixin;

import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.publication.client.JeiOptRuntimePublication;
import com.tonywww.jeioptimize.core.runtime.JeiOptStartupProgressState;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import mezz.jei.api.IModPlugin;
import mezz.jei.library.load.PluginCaller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

@Pseudo
@Mixin(targets = "mezz.jei.library.startup.JeiStarter", remap = false)
public abstract class JeiStarterRuntimeCallbacksMixin {
    @Redirect(
        method = "start()V",
        at = @At(
            value = "INVOKE",
            target = "Lmezz/jei/library/load/PluginCaller;callOnPlugins(Ljava/lang/String;Ljava/util/List;Ljava/util/function/Consumer;)V"
        )
    )
    private void jeiOptimize$runRuntimeCallbacksOnMainThread(
        String title,
        List<IModPlugin> plugins,
        Consumer<IModPlugin> callback
    ) {
        if (JeiOptExecutors.isJeiStartThread() && "Sending Runtime".equals(title)) {
            long generation = JeiOptExecutors.currentJeiStartGeneration();
            JeiOptExecutors.awaitJeiStartTask(JeiOptStartupProgressState.publicationFuture(generation));
            // Forge KubeJS exposes the runtime to scripts and has no unloading callback. Do not
            // yield after reaching it until installation completes, even if the slice runs long.
            int atomicFrom = plugins.size();
            for (int i = 0; i < plugins.size(); i++) {
                if ("dev.latvian.mods.kubejs.integration.forge.jei.JEIPlugin".equals(plugins.get(i).getClass().getName())) {
                    atomicFrom = i;
                    break;
                }
            }
            if (JeiOptFeatureFlags.budgetedPublication() && JeiOptCompatibilityState.modernRuntimePublication()) {
                // Record only calls which made it past any EMI/JEMI filtering.
                List<IModPlugin> entered = new ArrayList<>();
                JeiOptRuntimePublication.deferPlugins(generation, plugins, atomicFrom,
                    group -> PluginCaller.callOnPlugins(title, group, plugin -> {
                        entered.add(plugin);
                        callback.accept(plugin);
                    }),
                    () -> PluginCaller.callOnPlugins("Sending Runtime Unavailable", entered, IModPlugin::onRuntimeUnavailable));
            } else {
                // Legacy stop() always notifies the list, even if startup did not finish.
                JeiOptRuntimePublication.deferPlugins(generation, plugins, atomicFrom,
                    group -> PluginCaller.callOnPlugins(title, group, callback), null);
            }
        } else {
            PluginCaller.callOnPlugins(title, plugins, callback);
        }
    }
}
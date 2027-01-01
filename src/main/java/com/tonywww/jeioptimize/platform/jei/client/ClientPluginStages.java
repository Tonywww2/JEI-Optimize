package com.tonywww.jeioptimize.platform.jei.client;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;
import com.tonywww.jeioptimize.core.publication.client.RuntimePluginSlice;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.runtime.client.JeiOptTextMeasurement;
import mezz.jei.api.IModPlugin;
//? if forge {
import net.minecraftforge.fml.ModList;
//?} else {
/*import net.neoforged.fml.ModList;
*///?}

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

public final class ClientPluginStages {
    private static final String LOADER = "mezz.jei.library.load.PluginLoader";
    private static final String STARTER = "mezz.jei.library.startup.JeiStarter";
    private static final boolean ALLOW_EMPTY = !Boolean.getBoolean("jet.disableNextGeneration")
        && !Boolean.getBoolean("jet.disableEmptyPluginHandoffs");

    private ClientPluginStages() {}

    /** Called after the mod list is complete. A second owner must never initiate another async start. */
    public static boolean foreignOwner() {
        try {
            var mods = ModList.get();
            if (mods == null) return true;
            return mods.getMods().stream().anyMatch(info ->
                JeiOptCompatibilityState.foreignStartupId(info.getModId())
                    || JeiOptCompatibilityState.foreignStartupId(info.getDisplayName()));
        } catch (RuntimeException | LinkageError unavailable) {
            ModInfo.LOGGER.warn("JET cannot confirm JEI startup ownership", unavailable);
            return true;
        }
    }

    private static boolean known(Object call, String owner) {
        Class<?> type = call.getClass();
        if (!type.isHidden() || !type.isSynthetic() || !owner.equals(type.getNestHost().getName())) return false;
        var mods = ModList.get();
        return mods != null && !mods.isLoaded("emi") && !mods.isLoaded("jemi");
    }

    /** Even an empty method still runs through JEI's consumer, original timer and error handling. */
    public static boolean inheritedEmpty(String title, IModPlugin plugin, Consumer<IModPlugin> call) {
        if (!ALLOW_EMPTY) return false;
        String method = JeiOptCompatibilityState.emptyCallback(title);
        if (method == null) return false;
        String type = plugin.getClass().getName();
        if (!type.equals("com.yanny.ali.jei.compatibility.JeiCompatibility")
            && !type.equals("cy.jdkdigital.productivetrees.integrations.jei.ProductiveTreesJeiPlugin")) return false;
        try {
            if (!known(call, method.equals("configureJei") ? STARTER : LOADER)) return false;
            for (var candidate : IModPlugin.class.getMethods()) {
                if (candidate.isDefault() && candidate.getName().equals(method)) {
                    return plugin.getClass().getMethod(method, candidate.getParameterTypes())
                        .getDeclaringClass() == IModPlugin.class;
                }
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return false;
        }
        return false;
    }

    public static void categories(String title, List<IModPlugin> plugins, Consumer<IModPlugin> callback,
                                  Consumer<List<IModPlugin>> invoke) {
        boolean eligible = false;
        if ("Registering categories".equals(title) && plugins.size() >= 8 && JeiOptExecutors.isJeiStartThread()
            && JeiOptFeatureFlags.budgetedPublication() && JeiOptTextMeasurement.requiresClientThread()) {
            try {
                eligible = known(callback, LOADER);
            } catch (RuntimeException | LinkageError unavailable) {
                // Keep the original call.
            }
        }
        if (!eligible) {
            invoke.accept(plugins);
            return;
        }
        long generation = JeiOptExecutors.currentJeiStartGeneration();
        var done = new CompletableFuture<Void>();
        JeiOptRuntimeState.track(generation, done);
        // Keep the original list and native caller. Only the iterator's stopping point is changed.
        var timing = StartupProfile.handoff(title);
        try {
            JeiOptClientTickQueue.enqueue(generation, done, "categories", new java.util.function.BooleanSupplier() {
                int next;
                @Override public boolean getAsBoolean() {
                    long start = System.nanoTime();
                    long budget = JeiOptClientTickQueue.callbackBudget(start, false);
                    if (budget == 0) return false;
                    if (timing != null) timing.beginClient();
                    try (var phase = StartupProfile.phase("client-categories")) {
                        int first = next;
                        next += RuntimePluginSlice.dispatch(plugins.subList(first, plugins.size()), invoke, () ->
                            !done.isDone() && JeiOptRuntimeState.isCurrent(generation) && System.nanoTime() - start < budget);
                        if (phase != null) {
                            phase.frameId = JeiOptClientTickQueue.frameId();
                            phase.budgetNs = budget;
                            phase.count = next - first;
                            JeiOptClientTickQueue.processed(phase.count);
                        }
                    } finally {
                        if (timing != null) timing.endClient();
                    }
                    if (next < plugins.size()) return false;
                    done.complete(null);
                    return true;
                }
            });
            JeiOptExecutors.awaitJeiStartTask(done);
        } finally {
            done.cancel(false);
            if (timing != null) timing.close();
        }
    }
}

package com.tonywww.jeioptimize.platform.jei.client;

import com.tonywww.jeioptimize.core.diagnostics.client.RecipeWork;
import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.diagnostics.client.JeiPluginCallContext;
import com.tonywww.jeioptimize.platform.diagnostics.client.JeiPluginCallContext.ActivePluginCall;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.resources.ResourceLocation;
//? if forge {
import net.minecraftforge.fml.ModList;
//?} else {
/*import net.neoforged.fml.ModList;
*///?}

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

/**
 * One JEI recipe pass. Only audited, side-effect-free plugins can be collected ahead of their turn.
 * PluginCaller retains the loop, per-plugin timers, error handling and all writes to the live registry.
 */
public final class ParallelRecipePlugins implements Consumer<IModPlugin> {
    private final List<IModPlugin> order;
    private final Consumer<IModPlugin> callback;
    private final Set<String> allowed;
    private final BiPredicate<String, String> requiresClient;
    private final Runnable cleanup;
    private final int workers;
    private final ArrayDeque<CompletableFuture<Collector>> pending = new ArrayDeque<>();
    private int next;

    public static Consumer<IModPlugin> wrap(List<IModPlugin> plugins, Consumer<IModPlugin> callback,
            Set<String> allowed, BiPredicate<String, String> requiresClient, Runnable cleanup) {
        int workers = JeiOptFeatureFlags.workerThreads();
        if (workers < 2 || allowed.size() < 2 || plugins.size() < 2 || !knownCaller(callback)) {
            return callback;
        }
        try {
            // EMI/JEMI can redirect Consumer.accept and skip entries of the original list.
            ModList mods = ModList.get();
            if (mods == null || mods.isLoaded("emi") || mods.isLoaded("jemi")) {
                return callback;
            }
            return new ParallelRecipePlugins(plugins, callback, allowed, requiresClient, cleanup, workers);
        } catch (RuntimeException | LinkageError unavailable) {
            return callback;
        }
    }

    static boolean knownCaller(Consumer<IModPlugin> callback) {
        try {
            // All supported PluginLoader.createRecipeManager lambdas capture just RecipeRegistration.
            Class<?> type = callback.getClass();
            if (!type.isHidden() || !type.isSynthetic()
                || !"mezz.jei.library.load.PluginLoader".equals(type.getNestHost().getName())) {
                return false;
            }
            var fields = type.getDeclaredFields();
            return fields.length == 1 && fields[0].getType().getName()
                .equals("mezz.jei.library.load.registration.RecipeRegistration");
        } catch (RuntimeException | LinkageError unavailable) {
            return false;
        }
    }

    ParallelRecipePlugins(List<IModPlugin> plugins, Consumer<IModPlugin> callback, Set<String> allowed,
            BiPredicate<String, String> requiresClient, Runnable cleanup, int workers) {
        this.order = List.copyOf(plugins);
        this.callback = callback;
        this.allowed = allowed;
        this.requiresClient = requiresClient;
        this.cleanup = cleanup;
        this.workers = workers;
    }

    @Override
    public void accept(IModPlugin plugin) {
        if (next >= order.size() || order.get(next) != plugin || !JeiOptExecutors.isJeiStartThread() && !pending.isEmpty()) {
            // An unexpected redirect/order change disables speculation for the rest of this pass.
            next = order.size();
            pending.forEach(task -> task.cancel(false));
            pending.clear();
            callback.accept(plugin);
            return;
        }
        int start = next++;
        if (pending.isEmpty() && JeiOptExecutors.isJeiStartThread()) {
            submitGroup(start);
        }
        var task = pending.pollFirst();
        if (task == null) {
            callback.accept(plugin);
            return;
        }
        JeiOptExecutors.awaitJeiStartTask(task);
        Collector collected = task.join();
        if (collected.unsupported) {
            // No staged call has reached JEI. A misconfigured read-only plugin can run serially here.
            ModInfo.LOGGER.warn("JEI Optimize reverting {} to serial recipe registration, expected only addRecipes",
                plugin.getClass().getName());
            callback.accept(plugin);
        } else {
            callback.accept(new Replay(plugin, collected));
        }
    }

    private void submitGroup(int start) {
        List<ActivePluginCall> batch = new ArrayList<>(workers);
        for (int i = start; i < order.size() && batch.size() < workers; i++) {
            IModPlugin candidate = order.get(i);
            String type = candidate.getClass().getName();
            ResourceLocation id;
            try {
                id = candidate.getPluginUid();
            } catch (RuntimeException | LinkageError unavailable) {
                break;
            }
            if (id == null || !allowed.contains(id.toString()) || "jei".equals(id.getNamespace())
                || requiresClient.test(id.toString(), type)
                || batch.stream().anyMatch(previous -> previous.pluginUid().equals(id))) {
                break;
            }
            batch.add(new ActivePluginCall("Registering recipes", id, type));
        }
        if (batch.size() < 2) {
            return;
        }
        // A worker receives only its plugin, immutable context and per-thread cleanup. Do not
        // capture this pass (in particular the real callback / RecipeRegistration) in its task.
        Runnable clear = cleanup;
        for (int i = 0; i < batch.size(); i++) {
            JeiOptExecutors.checkJeiStartActive();
            IModPlugin plugin = order.get(start + i);
            ActivePluginCall context = batch.get(i);
            var task = JeiOptExecutors.supplyAsync(() -> Collector.collect(plugin, context, clear));
            JeiOptRuntimeState.track(context.generation(), task);
            pending.addLast(task);
        }
    }

    /** Let the original lambda supply the live registration at this plugin's original position. */
    private record Replay(IModPlugin plugin, Collector collected) implements IModPlugin {
        @Override
        public ResourceLocation getPluginUid() {
            return plugin.getPluginUid();
        }

        @Override
        public void registerRecipes(IRecipeRegistration registration) {
            for (var write : collected.writes) {
                JeiOptExecutors.checkJeiStartActive();
                write.accept(registration);
            }
            // In JEI, an exception after successful calls does not roll those calls back.
            if (collected.failure instanceof RuntimeException failure) {
                throw failure;
            }
            if (collected.failure instanceof Error failure) {
                throw failure;
            }
        }
    }

    private static final class Collector implements InvocationHandler {
        private final long generation;
        private final List<Consumer<IRecipeRegistration>> writes = new ArrayList<>();
        private volatile Thread owner = Thread.currentThread();
        private boolean unsupported;
        private Throwable failure;

        private Collector(long generation) {
            this.generation = generation;
        }

        static Collector collect(IModPlugin plugin, ActivePluginCall context, Runnable clear) {
            JeiOptExecutors.checkJeiStartGeneration(context.generation());
            Collector collector = new Collector(context.generation());
            try {
                IRecipeRegistration proxy;
                try {
                    proxy = (IRecipeRegistration) Proxy.newProxyInstance(IRecipeRegistration.class.getClassLoader(),
                        new Class<?>[]{IRecipeRegistration.class}, collector);
                } catch (RuntimeException | LinkageError unavailable) {
                    collector.unsupported = true;
                    return collector;
                }
                try {
                    RecipeWork.runPlugin(context, () -> plugin.registerRecipes(proxy));
                } catch (RuntimeException | Error failure) {
                    if (JeiOptExecutors.isJeiStartCancellation(failure) || failure instanceof VirtualMachineError) {
                        throw failure;
                    }
                    collector.failure = failure;
                }
                JeiOptExecutors.checkJeiStartGeneration(context.generation());
                return collector;
            } finally {
                collector.owner = null;
                clear.run();
            }
        }

        @Override
        @SuppressWarnings("unchecked")
        public Object invoke(Object proxy, Method method, Object[] args) {
            if (Thread.currentThread() != owner) {
                throw new IllegalStateException("Recipe collection cannot escape its worker callback");
            }
            JeiOptExecutors.checkJeiStartGeneration(generation);
            // Do not forward helpers, default methods or any other operation to a live registration.
            if (!method.getName().equals("addRecipes") || method.getReturnType() != void.class
                || method.getParameterCount() != 2 || method.getParameterTypes()[0] != mezz.jei.api.recipe.RecipeType.class
                || method.getParameterTypes()[1] != List.class) {
                unsupported = true;
                throw new UnsupportedOperationException("Read-only recipe plugin used " + method.getName());
            }
            var type = (mezz.jei.api.recipe.RecipeType<Object>) args[0];
            List<Object> recipes = args[1] == null ? null : new ArrayList<>((List<?>) args[1]);
            writes.add(registration -> registration.addRecipes(type, recipes));
            return null;
        }
    }
}

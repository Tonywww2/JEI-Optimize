package com.tonywww.jeioptimize.platform.jei.client;

import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptExecutors;
import com.tonywww.jeioptimize.platform.diagnostics.client.JeiPluginCallContext;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public final class TooltipParallelRecipePluginsTest {
    private TooltipParallelRecipePluginsTest() {}

    public static void verify() throws Exception {
        long generation = JeiOptRuntimeState.currentGeneration();
        try {
            JeiOptExecutors.runJeiStartAsync(generation, TooltipParallelRecipePluginsTest::verifyBarriers)
                .get(10, TimeUnit.SECONDS);
            // JDK 17's generated proxy initializes every parameter class with Class.forName(String).
            // JEI's addItemStackInfo would bootstrap ItemStack registries in this standalone JVM.
            // JDK 21+ resolves proxy parameters without initializing them.
            if (Runtime.version().feature() < 21) {
                return;
            }
            JeiOptExecutors.runJeiStartAsync(generation, TooltipParallelRecipePluginsTest::verifyReplay)
                .get(10, TimeUnit.SECONDS);
            var cancelled = JeiOptExecutors.runJeiStartAsync(generation, () -> {
                IModPlugin first = new Plugin("first", registration -> {
                    registration.addRecipes(null, List.of("stale"));
                    JeiOptRuntimeState.invalidate();
                });
                IModPlugin second = new Plugin("second", registration -> {});
                var pass = new ParallelRecipePlugins(List.of(first, second), plugin -> {
                    throw new AssertionError("cancelled plugin reached live registration");
                }, Set.of("test:first", "test:second"), (id, type) -> false, () -> {}, 2);
                pass.accept(first);
            });
            try {
                cancelled.get(10, TimeUnit.SECONDS);
                throw new AssertionError("world change must cancel staged writes");
            } catch (ExecutionException expected) {
                check(JeiOptExecutors.isJeiStartCancellation(expected.getCause()), "startup cancellation retained");
            }
        } finally {
            JeiOptExecutors.shutdownWorkerExecutor();
        }
    }

    private static void verifyBarriers() {
        Consumer<IRecipeRegistration> forbidden = registration -> {
            throw new AssertionError("a serial plugin was speculatively collected");
        };
        List<IModPlugin> order = List.of(new Plugin("first", forbidden), new Plugin("client", forbidden),
            new Plugin("second", forbidden), new Plugin("excluded", forbidden), new Plugin("last", forbidden));
        var allowed = Set.of("test:first", "test:client", "test:second", "test:last");
        List<IModPlugin> called = new ArrayList<>();
        Consumer<IModPlugin> callback = called::add;
        check(!ParallelRecipePlugins.knownCaller(callback), "unknown lambdas are not eligible");
        Runnable unexpectedWorker = () -> { throw new AssertionError("unexpected collection worker"); };
        var pass = new ParallelRecipePlugins(order, callback, allowed, (id, type) -> id.equals("test:client"),
            unexpectedWorker, 2);
        order.forEach(pass);
        check(called.equals(order), "client-only and excluded IDs separate isolated whitelisted plugins");
        called.clear();
        var redirected = new ParallelRecipePlugins(order, callback, allowed, (id, type) -> false, unexpectedWorker, 2);
        var filtered = order.subList(1, order.size());
        filtered.forEach(redirected);
        check(called.equals(filtered), "unexpected callback filtering preserves the actual JEI order");
    }

    private static void verifyReplay() {
        List<Object> writes = new ArrayList<>();
        IRecipeRegistration live = (IRecipeRegistration) Proxy.newProxyInstance(
            IRecipeRegistration.class.getClassLoader(), new Class<?>[]{IRecipeRegistration.class},
            (proxy, method, args) -> {
                check(JeiOptExecutors.isJeiStartThread(), "only the owner can access live registration");
                if ("addRecipes".equals(method.getName())) {
                    writes.addAll((List<?>) args[1]);
                } else {
                    check("getJeiHelpers".equals(method.getName()), "unexpected registration operation");
                    writes.add("helper");
                }
                return null;
            });
        CountDownLatch secondReady = new CountDownLatch(1);
        RuntimeException failure = new IllegalStateException("test plugin");
        IModPlugin first = new Plugin("first", registration -> {
            check(!JeiOptExecutors.isJeiStartThread(), "first plugin collected on a worker");
            check(JeiPluginCallContext.currentCall().orElseThrow().pluginId().equals("test:first"), "worker context");
            try {
                check(secondReady.await(5, TimeUnit.SECONDS), "both eligible plugins should start together");
            } catch (InterruptedException interrupted) {
                throw new AssertionError(interrupted);
            }
            var recipes = new ArrayList<>(List.of("one", "one"));
            registration.addRecipes(null, recipes);
            recipes.clear();
            registration.addRecipes(null, List.of("two"));
        });
        IModPlugin second = new Plugin("second", registration -> {
            registration.addRecipes(null, List.of("three"));
            secondReady.countDown();
            throw failure;
        });
        IModPlugin excluded = new Plugin("excluded", registration -> check(registration == live, "not whitelisted"));
        IModPlugin isolated = new Plugin("isolated", registration -> check(registration == live, "isolated plugin"));
        IModPlugin client = new Plugin("client", registration -> check(registration == live, "client-only barrier"));
        IModPlugin unsupported = new Plugin("unsupported", registration -> {
            registration.addRecipes(null, List.of("four"));
            registration.getJeiHelpers();
        });
        IModPlugin last = new Plugin("last", registration -> registration.addRecipes(null, List.of("five")));
        var order = List.of(first, second, excluded, isolated, client, unsupported, last);
        Consumer<IModPlugin> callback = plugin -> plugin.registerRecipes(live);
        AtomicInteger cleaned = new AtomicInteger();
        var pass = new ParallelRecipePlugins(order, callback, Set.of("test:first", "test:second", "test:isolated",
            "test:client", "test:unsupported", "test:last"), (id, type) -> id.equals("test:client"),
            cleaned::incrementAndGet, 2);
        for (IModPlugin plugin : order) {
            try {
                pass.accept(plugin);
                check(plugin != second, "plugin exception missing");
            } catch (RuntimeException thrown) {
                check(plugin == second && thrown == failure, "original exception at the original position");
            }
        }
        check(cleaned.get() == 4, "only adjacent, audited pairs were collected");
        check(writes.equals(List.of("one", "one", "two", "three", "four", "helper", "five")),
            "stable order, duplicates, list snapshots, partial failure and single serial fallback");
    }

    private record Plugin(String name, Consumer<IRecipeRegistration> action) implements IModPlugin {
        @Override
        public ResourceLocation getPluginUid() {
            return ResourceLocation.tryParse("test:" + name);
        }

        @Override
        public void registerRecipes(IRecipeRegistration registration) {
            action.accept(registration);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

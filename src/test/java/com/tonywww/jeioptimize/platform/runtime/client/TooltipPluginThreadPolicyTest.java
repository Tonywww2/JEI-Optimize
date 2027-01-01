package com.tonywww.jeioptimize.platform.runtime.client;

import com.tonywww.jeioptimize.core.config.JeiMainThreadPluginPolicy;
import com.tonywww.jeioptimize.platform.jei.client.TooltipParallelRecipePluginsTest;

public final class TooltipPluginThreadPolicyTest {
    public static void main(String[] args) throws Exception {
        //? if >=26.1 {
        /*check(!JeiOptTextMeasurement.usesVanillaMeasurement(Object.class),
            "Minecraft 26.1+ never treats text measurement as safe off the render thread");
        *///?} else {
        check(JeiOptTextMeasurement.usesVanillaMeasurement(net.minecraft.client.StringSplitter.class),
            "vanilla text measurement keeps category registration on the startup thread");
        check(!JeiOptTextMeasurement.usesVanillaMeasurement(Object.class),
            "a replaced text measurement engine routes category registration to the client thread");
        check(!JeiOptTextMeasurement.usesVanillaMeasurement(null),
            "an unavailable client font keeps the conservative route");
        //?}
        check(!JeiMainThreadPluginPolicy.requiresMainThread("test:plugin", "Registering recipes", () -> {
            throw new AssertionError("unrelated plugin phases must not access the font engine");
        }), "unrelated plugin can run on the startup thread");
        check(JeiMainThreadPluginPolicy.requiresMainThread("enderio:base", "Registering recipes", true),
            "runtime ingredient removal must use the client thread with an existing config");
        check(JeiMainThreadPluginPolicy.requiresMainThread("enderio:base", "Registering recipes", false),
            "runtime ingredient removal also requires the client thread on older Minecraft");
        check(JeiMainThreadPluginPolicy.requiresMainThread("occultism:jei", "Registering recipes", true),
            "ritual text layout stays on the client thread when measurement requires it");
        check(!JeiMainThreadPluginPolicy.requiresMainThread("occultism:jei", "Registering recipes", false),
            "vanilla text measurement does not require ritual recipe routing");
        check(JeiMainThreadPluginPolicy.requiresMainThread("example:plugin", "Registering categories", true),
            "category constructors measure text before recipe registration");
        check(!JeiMainThreadPluginPolicy.requiresMainThread("example:plugin", "Registering categories", false),
            "category registration stays eligible for background execution with vanilla text measurement");
        check(!JeiMainThreadPluginPolicy.requiresMainThread("example:plugin", "Registering recipes", true),
            "ordinary recipe plugins retain background execution");
        check(JeiMainThreadPluginPolicy.requiresMainThread("sgjourney:jei_plugin", "Registering recipes", false),
            "Stargate recipe registration removes runtime ingredients on the client thread");
        check(!JeiMainThreadPluginPolicy.requiresMainThread("sgjourney:jei_plugin", "Registering categories", false),
            "Stargate routing is limited to recipe registration");
        check(JeiMainThreadPluginPolicy.requiresMainThread("evolvedmekanism:jei_plugin", "Registering recipes", false),
            "Evolved Mekanism removes runtime ingredients before adding machine recipes");
        check(!JeiMainThreadPluginPolicy.requiresMainThread("evolvedmekanism:jei_plugin", "Registering recipe catalysts", false),
            "Evolved Mekanism catalyst registration can still run in the background");
        check(!JeiMainThreadPluginPolicy.requiresMainThread("enderio:machines", "Registering recipes", true),
            "only the callback that mutates runtime ingredients requires routing");
        check(!JeiMainThreadPluginPolicy.requiresMainThread("occultism:jei", "Registering ingredients", true),
            "ritual recipe routing does not move unrelated registration phases");
        check(JeiMainThreadPluginPolicy.requiresMainThread("jei:minecraft", "Registering ingredients", false),
            "creative tab enumeration retains its client thread requirement");
        for (String gui : new String[]{"jei:forge_gui", "jei:neoforge_gui"}) {
            check(JeiMainThreadPluginPolicy.requiresMainThread(gui, "Registering Runtime", false),
                "GUI runtime construction retains its client thread requirement");
            check(!JeiMainThreadPluginPolicy.requiresMainThread(gui, "Registering recipes", true),
                "GUI routing is limited to runtime construction");
        }
        check(JeiMainThreadPluginPolicy.requiresMainThread(null, "Registering recipes", false),
            "plugins with an unreadable ID retain the conservative route");
        check(JeiMainThreadPluginPolicy.requiresMainThread("blue_skies:jei_plugin", "Registering recipes", false),
            "existing built-in plugin routing is preserved");
        check(JeiMainThreadPluginPolicy.requiresMainThread("delightful:jei_plugin", "Registering recipes", false),
            "existing built-in plugin routing is preserved");
        TooltipParallelRecipePluginsTest.verify();
        System.out.println("TooltipPluginThreadPolicyTest passed");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

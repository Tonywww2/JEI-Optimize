package com.tonywww.jeioptimize.platform.runtime.client;

import net.minecraft.client.Minecraft;

/** Reads the live client on demand. No world, player or connection is held across reloads. */
public final class ClientContext {
    private ClientContext() {}

    public static boolean isSameThread() {
        return Minecraft.getInstance().isSameThread();
    }

    public static void execute(Runnable command) {
        Minecraft.getInstance().execute(command);
    }

    public static Object connection() {
        return Minecraft.getInstance().getConnection();
    }

    public static Object level() {
        return Minecraft.getInstance().level;
    }

    public static Object player() {
        return Minecraft.getInstance().player;
    }

    public static String language() {
        return Minecraft.getInstance().getLanguageManager().getSelected();
    }
}

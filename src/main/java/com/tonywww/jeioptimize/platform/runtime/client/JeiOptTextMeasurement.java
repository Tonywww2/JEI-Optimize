package com.tonywww.jeioptimize.platform.runtime.client;

import com.tonywww.jeioptimize.core.ModInfo;
/**
 * Decides whether JEI plugin work that measures text must stay on the client thread.
 *
 * <p>Minecraft 26.1+ can upload glyphs while measuring. Older versions only read glyph metrics, unless
 * another mod has replaced the font's {@code StringSplitter}: a replacement layout engine may keep shared,
 * render-thread-only state, so measuring from the startup thread races the render thread.
 */
public final class JeiOptTextMeasurement {
    private static volatile Class<?> reportedSplitter;

    private JeiOptTextMeasurement() {
    }

    public static boolean requiresClientThread() {
        //? if >=26.1 {
        /*return true;
        *///?} else {
        net.minecraft.client.gui.Font font = net.minecraft.client.Minecraft.getInstance().font;
        Class<?> splitter = font == null ? null : font.getSplitter().getClass();
        if (usesVanillaMeasurement(splitter)) {
            return false;
        }
        if (splitter != reportedSplitter) {
            reportedSplitter = splitter;
            ModInfo.LOGGER.info("JEI category registration runs on the client thread: client text measurement is provided by {}",
                splitter == null ? "an unavailable font" : splitter.getName());
        }
        return true;
        //?}
    }

    /** Only the vanilla splitter is known to measure text safely off the render thread. */
    public static boolean usesVanillaMeasurement(Class<?> splitterClass) {
        //? if >=26.1 {
        /*return false;
        *///?} else {
        return splitterClass == net.minecraft.client.StringSplitter.class;
        //?}
    }
}

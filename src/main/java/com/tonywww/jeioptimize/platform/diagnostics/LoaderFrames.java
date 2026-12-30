package com.tonywww.jeioptimize.platform.diagnostics;

/** Loader class-loading frames add no information to a watchdog report. */
public final class LoaderFrames {
    private LoaderFrames() {}

    public static boolean isLoading(String name) {
        return name.startsWith("net.minecraftforge.fml.loading") || name.startsWith("net.neoforged.fml.loading");
    }
}

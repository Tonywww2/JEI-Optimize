package com.tonywww.jeioptimize;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptConfig;
import com.tonywww.jeioptimize.platform.config.PlatformConfig;
import org.slf4j.Logger;

import java.util.function.Consumer;

/** Shared startup wiring. Do not load client classes from here. */
public final class JeiOptimize {
    public static final String MOD_ID = ModInfo.MOD_ID;
    public static final Logger LOGGER = ModInfo.LOGGER;

    private JeiOptimize() {}

    public static void bootstrap(Consumer<PlatformConfig> registerClientConfig) {
        registerClientConfig.accept(JeiOptConfig.SPEC);
    }
}

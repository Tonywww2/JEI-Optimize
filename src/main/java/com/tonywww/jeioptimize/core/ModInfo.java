package com.tonywww.jeioptimize.core;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Shared constants can be inlined by the early Mixin selector without loading the mod entry point. */
public final class ModInfo {
    public static final String MOD_ID = "justenoughthreads";
    public static final String CLIENT_CONFIG = MOD_ID + "-client.toml";
    public static final String LEGACY_CLIENT_CONFIG = "jei_optimize-client.toml";
    public static final Logger LOGGER = LoggerFactory.getLogger("com.tonywww.jeioptimize.JeiOptimize");

    private ModInfo() {}
}

package com.tonywww.jeioptimize.platform.config;

import com.tonywww.jeioptimize.core.ModInfo;
//? if forge {
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.loading.FMLPaths;
//?} else {
/*import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.ModConfigSpec;
*///?}

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Loader-backed config values, registration and migration of the old client file. */
public final class PlatformConfig {
    private static final String CONFIG_NAME = ModInfo.CLIENT_CONFIG;
    private static final String LEGACY_CONFIG_NAME = ModInfo.LEGACY_CLIENT_CONFIG;
    private boolean registered;

    //? if forge {
    private final ForgeConfigSpec spec;
    //?} else {
    /*private final ModConfigSpec spec;
    *///?}

    private PlatformConfig(Builder builder) {
        spec = builder.delegate.build();
    }

    public boolean isLoaded() {
        return spec.isLoaded();
    }

    public static final class Builder {
        //? if forge {
        private final ForgeConfigSpec.Builder delegate = new ForgeConfigSpec.Builder();
        //?} else {
        /*private final ModConfigSpec.Builder delegate = new ModConfigSpec.Builder();
        *///?}

        public void push(String section) {
            delegate.push(section);
        }

        public void pop() {
            delegate.pop();
        }

        public Builder comment(String... lines) {
            delegate.comment(lines);
            return this;
        }

        public Supplier<Boolean> define(String key, boolean value) {
            return delegate.define(key, value);
        }

        public Supplier<String> define(String key, String value) {
            return delegate.define(key, value);
        }

        public Supplier<Integer> defineInRange(String key, int value, int minimum, int maximum) {
            return delegate.defineInRange(key, value, minimum, maximum);
        }

        public Supplier<List<? extends String>> defineListAllowEmpty(
            String key, List<String> values, Predicate<Object> validator
        ) {
            return delegate.defineListAllowEmpty(key, values, validator);
        }

        public PlatformConfig build() {
            return new PlatformConfig(this);
        }
    }

    //? if forge {
    public void register() {
        if (registered) {
            return;
        }
        migrateLegacyConfig();
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, spec, CONFIG_NAME);
        registered = true;
    }
    //?} else {
    /*public void register(ModContainer container) {
        if (registered) {
            return;
        }
        migrateLegacyConfig();
        container.registerConfig(ModConfig.Type.CLIENT, spec, CONFIG_NAME);
        registered = true;
    }
    *///?}

    private static void migrateLegacyConfig() {
        Path configDir = FMLPaths.CONFIGDIR.get();
        Path current = configDir.resolve(CONFIG_NAME);
        Path legacy = configDir.resolve(LEGACY_CONFIG_NAME);
        if (Files.exists(current) || !Files.isRegularFile(legacy)) {
            return;
        }
        try {
            Files.copy(legacy, current);
            ModInfo.LOGGER.info("Migrated legacy config {} to {}", LEGACY_CONFIG_NAME, CONFIG_NAME);
        } catch (IOException e) {
            ModInfo.LOGGER.warn(
                "Could not migrate legacy config {} to {}; defaults will be used if the new file is absent",
                LEGACY_CONFIG_NAME,
                CONFIG_NAME,
                e
            );
        }
    }
}

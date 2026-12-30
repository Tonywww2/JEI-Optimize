package com.tonywww.jeioptimize.platform;

import com.tonywww.jeioptimize.JeiOptimize;
import com.tonywww.jeioptimize.platform.config.PlatformConfig;
//? if forge {
import net.minecraftforge.fml.common.Mod;
//?} else {
/*import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
*///?}

/** The only loader entry point. Selection runs earlier and never constructs the config spec. */
@Mod(JeiOptimize.MOD_ID)
public final class ModEntrypoint {
    //? if forge {
    public ModEntrypoint() {
        JeiOptimize.bootstrap(PlatformConfig::register);
    }
    //?} else {
    /*public ModEntrypoint(ModContainer container) {
        JeiOptimize.bootstrap(config -> config.register(container));
    }
    *///?}
}

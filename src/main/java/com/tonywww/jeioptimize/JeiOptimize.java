package com.tonywww.jeioptimize;

import com.tonywww.jeioptimize.config.JeiOptConfig;
import com.tonywww.jeioptimize.core.ModInfo;
//? if forge {
import net.minecraftforge.fml.common.Mod;
//?} else {
/*import net.neoforged.fml.common.Mod;
import net.neoforged.fml.ModContainer;
*///?}
import org.slf4j.Logger;

@Mod(JeiOptimize.MOD_ID)
public final class JeiOptimize {
    public static final String MOD_ID = ModInfo.MOD_ID;
    public static final Logger LOGGER = ModInfo.LOGGER;

    //? if forge {
    public JeiOptimize() {
        JeiOptConfig.register();
    }
    //?} else {
    /*public JeiOptimize(ModContainer container) {
        JeiOptConfig.register(container);
    }
    *///?}
}
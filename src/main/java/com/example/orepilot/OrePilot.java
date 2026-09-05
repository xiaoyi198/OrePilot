package com.example.orepilot;

import com.example.orepilot.config.OrePilotConfig;
import com.mojang.logging.LogUtils;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import org.slf4j.Logger;

@Mod(OrePilot.MOD_ID)
public final class OrePilot {
    public static final String MOD_ID = "orepilot";
    public static final Logger LOGGER = LogUtils.getLogger();

    public OrePilot() {
        ModLoadingContext.get().registerConfig(ModConfig.Type.CLIENT, OrePilotConfig.SPEC, OrePilotConfig.FILE_NAME);
    }
}

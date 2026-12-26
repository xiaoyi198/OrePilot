package com.example.orepilot;

import com.example.orepilot.client.ClientModEvents;
import com.example.orepilot.config.OrePilotConfig;
import com.mojang.logging.LogUtils;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

import org.slf4j.Logger;

@Mod(OrePilot.MOD_ID)
public final class OrePilot {
    public static final String MOD_ID = "orepilot";
    public static final Logger LOGGER = LogUtils.getLogger();

    public OrePilot(FMLJavaModLoadingContext context) {
        context.registerConfig(
                ModConfig.Type.CLIENT, OrePilotConfig.SPEC, OrePilotConfig.FILE_NAME);
        if (FMLEnvironment.dist == Dist.CLIENT) ClientModEvents.registerConfigScreen(context);
    }
}

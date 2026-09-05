package com.example.orepilot.client;

import com.example.orepilot.OrePilot;
import com.example.orepilot.config.MiningProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = OrePilot.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientForgeEvents {
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        AutomationController.INSTANCE.onClientTick(event);
        if (event.phase == TickEvent.Phase.END) {
            Minecraft minecraft = Minecraft.getInstance();
            if (OrePilotKeyMappings.OPEN_DASHBOARD.consumeClick()
                    && minecraft.player != null && minecraft.screen == null) {
                minecraft.setScreen(new OrePilotDashboardScreen(null));
            }
        }
    }

    @SubscribeEvent
    public static void onHud(RenderGuiOverlayEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) {
            return;
        }
        AutomationController controller = AutomationController.INSTANCE;
        MiningProfile profile = controller.currentProfile();
        String state = Component.translatable("state.orepilot."
                + controller.getState().name().toLowerCase(java.util.Locale.ROOT)).getString();
        String inventory = String.format(java.util.Locale.ROOT, "%.0f%%",
                InventoryManager.occupiedRatio(minecraft.player) * 100.0D);
        String line = Component.translatable("hud.orepilot.status", state, inventory,
                profile.minY, profile.maxY).getString();
        GuiGraphics graphics = event.getGuiGraphics();
        int width = minecraft.getWindow().getGuiScaledWidth();
        int height = minecraft.getWindow().getGuiScaledHeight();
        int textWidth = minecraft.font.width(line);
        int left = width - textWidth - 8;
        int top = height - 42;
        graphics.fill(left - 4, top - 3, width - 4, top + 11, 0x90000000);
        graphics.drawString(minecraft.font, line, left, top, 0xFFFFFF);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        AutomationController.INSTANCE.onLogout(event);
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        OrePilotCommands.register(event);
    }

    private ClientForgeEvents() {
    }
}

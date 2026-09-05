package com.example.orepilot.client;

import com.example.orepilot.OrePilot;
import com.example.orepilot.config.MiningProfile;
import com.example.orepilot.config.OrePilotConfig;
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
    private static StorageManager.StorageSummary hudStorageSummary =
            new StorageManager.StorageSummary(0, 0);
    private static int hudRefreshTicks;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        AutomationController.INSTANCE.onClientTick(event);
        if (event.phase == TickEvent.Phase.END) {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.player != null && minecraft.level != null && ++hudRefreshTicks >= 10) {
                hudStorageSummary = AutomationController.INSTANCE.getStorageSummary(minecraft);
                hudRefreshTicks = 0;
            }
            if (OrePilotKeyMappings.OPEN_DASHBOARD.consumeClick()
                    && minecraft.player != null && minecraft.screen == null) {
                minecraft.setScreen(new OrePilotDashboardScreen(null));
            }
        }
    }

    @SubscribeEvent
    public static void onHud(RenderGuiOverlayEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null
                || !OrePilotConfig.HUD_ENABLED.get()
                || event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()) {
            return;
        }
        AutomationController controller = AutomationController.INSTANCE;
        MiningProfile profile = controller.currentProfile();
        String state = Component.translatable("state.orepilot."
                + controller.getState().name().toLowerCase(java.util.Locale.ROOT)).getString();
        String inventory = String.format(java.util.Locale.ROOT, "%.0f%%",
                InventoryManager.occupiedRatio(minecraft.player) * 100.0D);
        String task = profile.name == null ? "default" : profile.name;
        int toolDurability = InventoryManager.highestPickaxeDurabilityPercent(minecraft.player);
        String tool = toolDurability < 0
                ? Component.translatable("hud.orepilot.tool_missing").getString()
                : Component.translatable("hud.orepilot.tool_percent", toolDurability).getString();
        String line1 = Component.translatable("hud.orepilot.status", state).getString();
        String line2 = Component.translatable("hud.orepilot.task", task, inventory).getString();
        String line3 = Component.translatable("hud.orepilot.storage",
                hudStorageSummary.chestCount(), hudStorageSummary.usableChestCount(), tool,
                InventoryManager.countTorches(minecraft.player), profile.minimumTorchCount,
                InventoryManager.countFood(minecraft.player), profile.minimumFoodCount,
                InventoryManager.countWaterBuckets(minecraft.player)).getString();
        String detail = !controller.getLastError().isBlank()
                ? Component.translatable("hud.orepilot.detail", controller.getLastError()).getString()
                : controller.getActivityMessage().isBlank()
                ? Component.translatable("hud.orepilot.ready").getString()
                : controller.getActivityMessage();
        GuiGraphics graphics = event.getGuiGraphics();
        int width = minecraft.getWindow().getGuiScaledWidth();
        int height = minecraft.getWindow().getGuiScaledHeight();
        int textWidth = Math.max(Math.max(minecraft.font.width(line1), minecraft.font.width(line2)),
                Math.max(minecraft.font.width(line3), minecraft.font.width(detail)));
        int left = width - textWidth - 8;
        int top = height - 70;
        graphics.fill(left - 4, top - 3, width - 4, top + 52, 0x90000000);
        graphics.drawString(minecraft.font, line1, left, top, 0xFFFFFF);
        graphics.drawString(minecraft.font, line2, left, top + 12, 0xD0D0D0);
        graphics.drawString(minecraft.font, line3, left, top + 24, 0xD0D0D0);
        graphics.drawString(minecraft.font, detail, left, top + 36, 0xD0D0D0);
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

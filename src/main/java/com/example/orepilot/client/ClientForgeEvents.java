package com.example.orepilot.client;

import com.example.orepilot.OrePilot;
import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.List;

@Mod.EventBusSubscriber(
        modid = OrePilot.MOD_ID,
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientForgeEvents {
    private static final AutomationController CONTROL = AutomationController.INSTANCE;
    private static List<String> lines = List.of();
    private static int next;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) LootIndex.prepare();
        CONTROL.onClientTick();
        CatalogExporter.tick(mc);
        OrePilotKeyMappings.poll(mc);
        if (mc.player == null || !OrePilotConfig.HUD_ENABLED.get() || --next > 0) return;
        next = 5;
        var p = mc.player;
        var profile = CONTROL.currentProfile();
        int tool = InventoryManager.highestPickaxeDurabilityPercent(p);
        lines =
                List.of(
                        "OrePilot  /  " + CONTROL.stateText().getString() + "  ·  " + profile.name,
                        Component.translatable(
                                        "hud.orepilot.inventory",
                                        Math.round(InventoryManager.occupiedRatio(p) * 100),
                                        tool < 0 ? "—" : tool + "%",
                                        InventoryManager.countFood(p))
                                .getString(),
                        CONTROL.stats().getString(),
                        CONTROL.getState() == AutomationState.IDLE
                                ? Component.translatable("hud.orepilot.ready").getString()
                                : CONTROL.getActivityMessage());
    }

    @SubscribeEvent
    public static void onHud(RenderGuiOverlayEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null
                || mc.options.hideGui
                || !OrePilotConfig.HUD_ENABLED.get()
                || event.getOverlay() != VanillaGuiOverlay.HOTBAR.type()
                || mc.screen != null) return;
        var g = event.getGuiGraphics();
        int w = mc.getWindow().getGuiScaledWidth();
        int width =
                Math.min(
                        Math.min(208, w - 24),
                        lines.stream().mapToInt(mc.font::width).max().orElse(80));
        int x = w - width - 10;
        int y = mc.getWindow().getGuiScaledHeight() - 103;
        int tint =
                !CONTROL.getLastError().isEmpty()
                        ? 0xFFFF9A7B
                        : CONTROL.running() ? 0xFF69E3C1 : 0xFF9FB8C9;
        g.fill(x - 5, y - 5, w - 5, y + 45, 0xCB101922);
        g.fill(x - 6, y - 5, x - 4, y + 45, tint);
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(
                    mc.font,
                    mc.font.plainSubstrByWidth(lines.get(i), width),
                    x,
                    y + 11 * i,
                    i == 0 || i == 3 ? tint : 0xFFDBE6EC,
                    false);
        }
    }

    @SubscribeEvent
    public static void onKey(ScreenEvent.KeyPressed.Pre event) {
        if (CONTROL.ownsMenu()
                && event.getScreen()
                        instanceof
                        net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>
                && OrePilotKeyMappings.interrupt(event.getKeyCode(), event.getScanCode()))
            event.setCanceled(true);
    }

    @SubscribeEvent
    public static void protectShelves(
            net.minecraftforge.event.entity.player.PlayerInteractEvent.LeftClickBlock event) {
        if (!event.getLevel().isClientSide()
                || !CONTROL.hasSession()
                || !event.isCancelable()
                || event.getEntity() != Minecraft.getInstance().player) return;
        if (DepotBook.protectedBlock(event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        CONTROL.onLogout();
        CatalogExporter.cancel();
        lines = List.of();
        next = 0;
    }

    @SubscribeEvent
    public static void onRegisterClientCommands(RegisterClientCommandsEvent event) {
        OrePilotCommands.register(event);
    }

    private ClientForgeEvents() {}
}

package com.example.orepilot.client;

import com.example.orepilot.config.OrePilotConfig;
import com.example.orepilot.config.MiningProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.Locale;

public final class OrePilotDashboardScreen extends Screen {
    private final Screen parent;
    private StorageManager.StorageSummary storageSummary = new StorageManager.StorageSummary(0, 0);
    private int summaryRefreshTicks;

    public OrePilotDashboardScreen(Screen parent) {
        super(Component.translatable("screen.orepilot.dashboard.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int left = width / 2 - 160;
        int top = Math.max(20, height / 2 - 140);
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.dashboard.start"),
                        button -> AutomationController.INSTANCE.start())
                .bounds(left, top + 146, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.dashboard.pause"),
                        button -> AutomationController.INSTANCE.pause())
                .bounds(left + 105, top + 146, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.dashboard.resume"),
                        button -> AutomationController.INSTANCE.resume())
                .bounds(left + 210, top + 146, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.dashboard.stop"),
                        button -> AutomationController.INSTANCE.stop())
                .bounds(left, top + 172, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.dashboard.config"),
                        button -> minecraft.setScreen(new OrePilotConfigScreen(this)))
                .bounds(left + 105, top + 172, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.dashboard.set_home"),
                        button -> AutomationController.INSTANCE.setHome())
                .bounds(left, top + 198, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.dashboard.set_chest"),
                        button -> AutomationController.INSTANCE.setChest())
                .bounds(left + 105, top + 198, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.dashboard.set_crafting"),
                        button -> AutomationController.INSTANCE.setCrafting())
                .bounds(left + 210, top + 198, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.dashboard.profile"),
                        button -> minecraft.setScreen(new OrePilotMiningProfileScreen(this)))
                .bounds(left, top + 224, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.dashboard.detect"),
                        button -> AutomationController.INSTANCE.autoDetectStations())
                .bounds(left + 105, top + 224, 100, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.dashboard.supplies"),
                        button -> minecraft.setScreen(new OrePilotSupplyScreen(this)))
                .bounds(left + 210, top + 224, 100, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
                .bounds(left + 210, top + 250, 100, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);

        int center = width / 2;
        int left = center - 160;
        int top = Math.max(20, height / 2 - 140);
        graphics.fill(left - 8, top - 8, left + 318, top + 280, 0xB0101010);
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, center, top - 24, 0xFFFFFF);

        AutomationController controller = AutomationController.INSTANCE;
        String inventory = minecraft.player == null ? "-"
                : String.format(Locale.ROOT, "%.0f%%",
                InventoryManager.occupiedRatio(minecraft.player) * 100.0D);
        graphics.drawString(font, Component.translatable("screen.orepilot.dashboard.state",
                stateText(controller.getState())), left, top, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.dashboard.inventory", inventory),
                left, top + 18, 0xD0D0D0);
        graphics.drawString(font, Component.translatable("screen.orepilot.dashboard.storage",
                storageSummary.chestCount(), storageSummary.usableChestCount()), left, top + 36, 0xD0D0D0);
        MiningProfile profile = controller.currentProfile();
        graphics.drawString(font, Component.translatable("screen.orepilot.dashboard.profile",
                profile.name, profile.minY, profile.maxY), left, top + 54, 0xD0D0D0);
        String error = controller.getLastError().isBlank() ? "-"
                : controller.getLastError();
        error = font.plainSubstrByWidth(error, 300);
        graphics.drawString(font, Component.translatable("screen.orepilot.dashboard.error", error),
                left, top + 72, 0xFF7777);
        graphics.drawString(font, Component.translatable("screen.orepilot.dashboard.home",
                positionText(controller.getConfiguredHome())), left, top + 90, 0xD0D0D0);
        graphics.drawString(font, Component.translatable("screen.orepilot.dashboard.chest",
                positionText(controller.getConfiguredStorageAnchor())), left, top + 108, 0xD0D0D0);
        graphics.drawString(font, Component.translatable("screen.orepilot.dashboard.crafting",
                positionText(controller.getConfiguredCraftingTable())), left, top + 126, 0xD0D0D0);
    }

    @Override
    public void tick() {
        super.tick();
        if (++summaryRefreshTicks >= 10) {
            storageSummary = AutomationController.INSTANCE.getStorageSummary(Minecraft.getInstance());
            summaryRefreshTicks = 0;
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    private static Component stateText(AutomationState state) {
        return Component.translatable("state.orepilot." + state.name().toLowerCase(Locale.ROOT));
    }

    private static String positionText(java.util.Optional<WorldPosition> position) {
        return position.map(value -> value.dimension() + " " + value.blockPos().toShortString()).orElse("-");
    }
}

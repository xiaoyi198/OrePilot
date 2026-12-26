package com.example.orepilot.client;

import com.example.orepilot.config.CombatStrategy;
import com.example.orepilot.config.ExecutionPolicy;
import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

public final class OrePilotConfigScreen extends Screen {
    private final Screen parent;
    private CombatStrategy combatStrategy = OrePilotConfig.COMBAT_STRATEGY.get();
    private ExecutionPolicy executionPolicy = OrePilotConfig.EXECUTION_POLICY.get().current();
    private boolean autoEat = OrePilotConfig.AUTO_EAT.get();
    private boolean autoRevive = OrePilotConfig.AUTO_REVIVE.get();
    private boolean autoCraftChest = OrePilotConfig.AUTO_CRAFT_CHEST.get();
    private boolean autoPlaceChest = OrePilotConfig.AUTO_PLACE_CHEST.get();
    private boolean hudEnabled = OrePilotConfig.HUD_ENABLED.get();
    private EditBox inventoryThreshold;
    private EditBox minimumHealth;
    private EditBox hostileRadius;
    private EditBox storageScanRadius;
    private Component validationMessage = Component.empty();

    public OrePilotConfigScreen(Screen parent) {
        super(Component.translatable("screen.orepilot.config.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int top = (height - 224) / 2;
        int side = Math.min(192, width / 2 - 10);
        int left = width / 2 - side;
        int right = width / 2 + 2;
        int field = right + side - 65;
        inventoryThreshold =
                numericBox(field, top + 18, OrePilotConfig.INVENTORY_FULL_THRESHOLD.get());
        minimumHealth = numericBox(field, top + 41, OrePilotConfig.MINIMUM_HEALTH.get());
        hostileRadius = numericBox(field, top + 64, OrePilotConfig.HOSTILE_RADIUS.get());
        storageScanRadius = numericBox(field, top + 87, OrePilotConfig.STORAGE_SCAN_RADIUS.get());
        storageScanRadius.setValue(Integer.toString(OrePilotConfig.STORAGE_SCAN_RADIUS.get()));

        addRenderableWidget(
                CycleButton.<CombatStrategy>builder(OrePilotConfigScreen::strategyName)
                        .withValues(List.of(CombatStrategy.values()))
                        .withInitialValue(combatStrategy)
                        .create(
                                left,
                                top + 111,
                                side - 2,
                                20,
                                Component.translatable("screen.orepilot.combat_strategy"),
                                (button, value) -> combatStrategy = value));
        addRenderableWidget(
                CycleButton.<ExecutionPolicy>builder(OrePilotConfigScreen::policyName)
                        .withValues(List.of(ExecutionPolicy.ASK_ON_JOIN, ExecutionPolicy.ALLOWLIST))
                        .withInitialValue(executionPolicy)
                        .create(
                                right,
                                top + 111,
                                side - 2,
                                20,
                                Component.translatable("screen.orepilot.execution_policy"),
                                (button, value) -> executionPolicy = value));
        addRenderableWidget(
                CycleButton.onOffBuilder(autoEat)
                        .create(
                                left,
                                top + 133,
                                side - 2,
                                20,
                                Component.translatable("screen.orepilot.auto_eat"),
                                (button, value) -> autoEat = value));
        addRenderableWidget(
                CycleButton.onOffBuilder(autoRevive)
                        .create(
                                right,
                                top + 133,
                                side - 2,
                                20,
                                Component.translatable("screen.orepilot.auto_revive"),
                                (button, value) -> autoRevive = value));
        addRenderableWidget(
                CycleButton.onOffBuilder(autoCraftChest)
                        .create(
                                left,
                                top + 155,
                                side - 2,
                                20,
                                Component.translatable("screen.orepilot.auto_craft_chest"),
                                (button, value) -> autoCraftChest = value));
        addRenderableWidget(
                CycleButton.onOffBuilder(autoPlaceChest)
                        .create(
                                right,
                                top + 155,
                                side - 2,
                                20,
                                Component.translatable("screen.orepilot.auto_place_chest"),
                                (button, value) -> autoPlaceChest = value));
        addRenderableWidget(
                CycleButton.onOffBuilder(hudEnabled)
                        .create(
                                left,
                                top + 177,
                                side - 2,
                                20,
                                Component.translatable("screen.orepilot.hud_enabled"),
                                (button, value) -> hudEnabled = value));
        addRenderableWidget(
                Button.builder(CommonComponents.GUI_DONE, b -> saveAndClose())
                        .bounds(left, top + 202, side - 2, 20)
                        .build());
        addRenderableWidget(
                Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                        .bounds(right, top + 202, side - 2, 20)
                        .build());

        inventoryThreshold.setHint(
                Component.translatable("screen.orepilot.inventory_threshold.hint"));
        minimumHealth.setHint(Component.translatable("screen.orepilot.minimum_health.hint"));
        hostileRadius.setHint(Component.translatable("screen.orepilot.hostile_radius.hint"));
        storageScanRadius.setHint(
                Component.translatable("screen.orepilot.storage_scan_radius.hint"));
    }

    private EditBox numericBox(int x, int y, double value) {
        EditBox editBox = new EditBox(font, x, y, 60, 18, Component.empty());
        editBox.setValue(String.format(Locale.ROOT, "%.2f", value));
        addRenderableWidget(editBox);
        return editBox;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        int center = width / 2;
        int left = center - Math.min(192, center - 10);
        int top = (height - 224) / 2;
        graphics.fill(left - 5, top - 5, width - left + 5, top + 228, 0xEF101922);
        graphics.drawCenteredString(font, title, center, top + 2, 0xFF69E3C1);
        String[] labels = {
            "inventory_threshold", "minimum_health", "hostile_radius", "storage_scan_radius"
        };
        for (int i = 0; i < labels.length; i++)
            graphics.drawString(
                    font,
                    Component.translatable("screen.orepilot." + labels[i]),
                    left,
                    top + 23 + i * 23,
                    0xFFD4E4EF);
        graphics.drawString(
                font,
                font.plainSubstrByWidth(validationMessage.getString(), center - left - 6),
                center + 4,
                top + 183,
                0xFFFF977A);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private void saveAndClose() {
        try {
            double inventory = Double.parseDouble(inventoryThreshold.getValue());
            double health = Double.parseDouble(minimumHealth.getValue());
            double radius = Double.parseDouble(hostileRadius.getValue());
            int scanRadius = Integer.parseInt(storageScanRadius.getValue());
            if (!Double.isFinite(inventory)
                    || !Double.isFinite(health)
                    || !Double.isFinite(radius)
                    || inventory < 0.10D
                    || inventory > 1.00D
                    || health < 1.0D
                    || health > 20.0D
                    || radius < 1.0D
                    || radius > 32.0D
                    || scanRadius < 2
                    || scanRadius > 32) {
                validationMessage =
                        Component.translatable("screen.orepilot.invalid_range")
                                .withStyle(ChatFormatting.RED);
                return;
            }
            OrePilotConfig.INVENTORY_FULL_THRESHOLD.set(inventory);
            OrePilotConfig.MINIMUM_HEALTH.set(health);
            OrePilotConfig.HOSTILE_RADIUS.set(radius);
            OrePilotConfig.COMBAT_STRATEGY.set(combatStrategy);
            OrePilotConfig.EXECUTION_POLICY.set(executionPolicy);
            OrePilotConfig.AUTO_EAT.set(autoEat);
            OrePilotConfig.AUTO_REVIVE.set(autoRevive);
            OrePilotConfig.AUTO_CRAFT_CHEST.set(autoCraftChest);
            OrePilotConfig.STORAGE_SCAN_RADIUS.set(scanRadius);
            OrePilotConfig.AUTO_PLACE_CHEST.set(autoPlaceChest);
            OrePilotConfig.HUD_ENABLED.set(hudEnabled);
            OrePilotConfig.save();
            onClose();
        } catch (NumberFormatException invalidNumber) {
            validationMessage =
                    Component.translatable("screen.orepilot.invalid_number")
                            .withStyle(ChatFormatting.RED);
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    private static Component strategyName(CombatStrategy strategy) {
        return Component.translatable(
                "strategy.orepilot." + strategy.name().toLowerCase(Locale.ROOT));
    }

    private static Component policyName(ExecutionPolicy policy) {
        return Component.translatable("policy.orepilot." + policy.name().toLowerCase(Locale.ROOT));
    }
}

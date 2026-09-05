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
    private ExecutionPolicy executionPolicy = OrePilotConfig.EXECUTION_POLICY.get();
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
        int center = width / 2;
        int controlX = center + 10;
        int labelX = center - 155;
        int top = Math.max(10, height / 2 - 165);

        inventoryThreshold = numericBox(controlX, top, OrePilotConfig.INVENTORY_FULL_THRESHOLD.get());
        minimumHealth = numericBox(controlX, top + 26, OrePilotConfig.MINIMUM_HEALTH.get());
        hostileRadius = numericBox(controlX, top + 52, OrePilotConfig.HOSTILE_RADIUS.get());
        storageScanRadius = numericBox(controlX, top + 78, OrePilotConfig.STORAGE_SCAN_RADIUS.get());

        addRenderableWidget(CycleButton.<CombatStrategy>builder(OrePilotConfigScreen::strategyName)
                .withValues(List.of(CombatStrategy.values()))
                .withInitialValue(combatStrategy)
                .create(controlX, top + 104, 145, 20, Component.translatable("screen.orepilot.combat_strategy"),
                        (button, value) -> combatStrategy = value));
        addRenderableWidget(CycleButton.<ExecutionPolicy>builder(OrePilotConfigScreen::policyName)
                .withValues(List.of(ExecutionPolicy.values()))
                .withInitialValue(executionPolicy)
                .create(controlX, top + 130, 145, 20, Component.translatable("screen.orepilot.execution_policy"),
                        (button, value) -> executionPolicy = value));
        addRenderableWidget(CycleButton.onOffBuilder(autoEat)
                .create(controlX, top + 156, 145, 20, Component.translatable("screen.orepilot.auto_eat"),
                        (button, value) -> autoEat = value));
        addRenderableWidget(CycleButton.onOffBuilder(autoRevive)
                .create(controlX, top + 182, 145, 20, Component.translatable("screen.orepilot.auto_revive"),
                        (button, value) -> autoRevive = value));
        addRenderableWidget(CycleButton.onOffBuilder(autoCraftChest)
                .create(controlX, top + 208, 145, 20, Component.translatable("screen.orepilot.auto_craft_chest"),
                        (button, value) -> autoCraftChest = value));
        addRenderableWidget(CycleButton.onOffBuilder(autoPlaceChest)
                .create(controlX, top + 234, 145, 20, Component.translatable("screen.orepilot.auto_place_chest"),
                        (button, value) -> autoPlaceChest = value));
        addRenderableWidget(CycleButton.onOffBuilder(hudEnabled)
                .create(controlX, top + 260, 145, 20, Component.translatable("screen.orepilot.hud_enabled"),
                        (button, value) -> hudEnabled = value));

        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> saveAndClose())
                .bounds(center - 154, top + 294, 150, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(center + 4, top + 294, 150, 20).build());

        inventoryThreshold.setHint(Component.translatable("screen.orepilot.inventory_threshold.hint"));
        minimumHealth.setHint(Component.translatable("screen.orepilot.minimum_health.hint"));
        hostileRadius.setHint(Component.translatable("screen.orepilot.hostile_radius.hint"));
        storageScanRadius.setHint(Component.translatable("screen.orepilot.storage_scan_radius.hint"));
    }

    private EditBox numericBox(int x, int y, double value) {
        EditBox editBox = new EditBox(font, x, y, 145, 20, Component.empty());
        editBox.setValue(String.format(Locale.ROOT, "%.2f", value));
        addRenderableWidget(editBox);
        return editBox;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        int center = width / 2;
        int labelX = center - 155;
        int top = Math.max(10, height / 2 - 165);
        graphics.drawCenteredString(font, title, center, top - 24, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.inventory_threshold"), labelX, top + 6, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.minimum_health"), labelX, top + 32, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.hostile_radius"), labelX, top + 58, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.storage_scan_radius"), labelX, top + 84, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.hud_enabled"),
                labelX, top + 266, 0xFFFFFF);
        graphics.drawCenteredString(font, validationMessage, center, top + 286, 0xFF5555);
    }

    private void saveAndClose() {
        try {
            double inventory = Double.parseDouble(inventoryThreshold.getValue());
            double health = Double.parseDouble(minimumHealth.getValue());
            double radius = Double.parseDouble(hostileRadius.getValue());
            int scanRadius = Integer.parseInt(storageScanRadius.getValue());
            if (inventory < 0.10D || inventory > 1.00D || health < 1.0D || health > 20.0D
                    || radius < 1.0D || radius > 32.0D || scanRadius < 2 || scanRadius > 32) {
                validationMessage = Component.translatable("screen.orepilot.invalid_range").withStyle(ChatFormatting.RED);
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
            validationMessage = Component.translatable("screen.orepilot.invalid_number").withStyle(ChatFormatting.RED);
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }

    private static Component strategyName(CombatStrategy strategy) {
        return Component.translatable("strategy.orepilot." + strategy.name().toLowerCase(Locale.ROOT));
    }

    private static Component policyName(ExecutionPolicy policy) {
        return Component.translatable("policy.orepilot." + policy.name().toLowerCase(Locale.ROOT));
    }
}

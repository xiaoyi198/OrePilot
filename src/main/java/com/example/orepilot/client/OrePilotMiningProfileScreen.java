package com.example.orepilot.client;

import com.example.orepilot.config.MiningProfile;
import com.example.orepilot.config.MiningProfileStore;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.List;

public final class OrePilotMiningProfileScreen extends Screen {
    private final Screen parent;
    private EditBox minY;
    private EditBox maxY;
    private EditBox minimumTorches;
    private EditBox minimumFood;
    private EditBox targetInput;
    private EditBox blacklistInput;
    private EditBox newProfileInput;
    private boolean stopWhenTargetsExhausted;
    private boolean autoResupplyTools;
    private boolean autoResupplyTorches;
    private boolean autoResupplyFood;
    private boolean autoResupplyWater;
    private Component validationMessage = Component.empty();

    public OrePilotMiningProfileScreen(Screen parent) {
        super(Component.translatable("screen.orepilot.profile.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        MiningProfile profile = AutomationController.INSTANCE.currentProfile();
        int left = width / 2 - 175;
        int top = Math.max(8, height / 2 - 155);
        stopWhenTargetsExhausted = profile.stopWhenTargetsExhausted;
        autoResupplyTools = profile.autoResupplyTools;
        autoResupplyTorches = profile.autoResupplyTorches;
        autoResupplyFood = profile.autoResupplyFood;
        autoResupplyWater = profile.autoResupplyWater;

        List<String> names = MiningProfileStore.list(profile.dimension).stream()
                .map(value -> value.name)
                .toList();
        addRenderableWidget(CycleButton.<String>builder(Component::literal)
                .withValues(names)
                .withInitialValue(profile.name)
                .create(left + 118, top, 148, 20,
                        Component.translatable("screen.orepilot.profile.active"),
                        (button, value) -> switchProfile(profile.dimension, value)));
        newProfileInput = textBox(left + 118, top + 26, 148,
                "screen.orepilot.profile.new_name_hint");
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.profile.create"),
                        button -> createProfile(profile.dimension))
                .bounds(left + 270, top + 26, 80, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.profile.delete"),
                        button -> deleteProfile(profile.dimension, profile.name))
                .bounds(left + 270, top, 80, 20).build());

        addRenderableWidget(CycleButton.onOffBuilder(stopWhenTargetsExhausted)
                .create(left, top + 78, 110, 20,
                        Component.translatable("screen.orepilot.profile.stop_when_complete"),
                        (button, value) -> stopWhenTargetsExhausted = value));
        addRenderableWidget(CycleButton.onOffBuilder(autoResupplyTools)
                .create(left + 118, top + 78, 110, 20,
                        Component.translatable("screen.orepilot.profile.auto_tools"),
                        (button, value) -> autoResupplyTools = value));
        addRenderableWidget(CycleButton.onOffBuilder(autoResupplyTorches)
                .create(left + 236, top + 78, 114, 20,
                        Component.translatable("screen.orepilot.profile.auto_torches"),
                        (button, value) -> autoResupplyTorches = value));
        minimumTorches = numericBox(left + 118, top + 104, profile.minimumTorchCount);
        addRenderableWidget(CycleButton.onOffBuilder(autoResupplyFood)
                .create(left, top + 104, 110, 20,
                        Component.translatable("screen.orepilot.profile.auto_food"),
                        (button, value) -> autoResupplyFood = value));
        minimumFood = numericBox(left + 246, top + 104, profile.minimumFoodCount);
        addRenderableWidget(CycleButton.onOffBuilder(autoResupplyWater)
                .create(left, top + 130, 110, 20,
                        Component.translatable("screen.orepilot.profile.auto_water"),
                        (button, value) -> autoResupplyWater = value));
        minY = numericBox(left + 118, top + 52, profile.minY);
        maxY = numericBox(left + 258, top + 52, profile.maxY);
        targetInput = textBox(left, top + 156, 118, "screen.orepilot.profile.target_hint");
        blacklistInput = textBox(left, top + 206, 118,
                "screen.orepilot.profile.blacklist_hint");

        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.profile.add"),
                        button -> addTarget(false))
                .bounds(left + 122, top + 156, 70, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.profile.menu"),
                        button -> minecraft.setScreen(new OrePilotBlockPickerScreen(this, false)))
                .bounds(left + 196, top + 156, 70, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.profile.crosshair"),
                        button -> {
                            AutomationController.INSTANCE.addOreFromCrosshair();
                            rebuildWidgets();
                        })
                .bounds(left + 270, top + 156, 80, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.profile.add"),
                        button -> addTarget(true))
                .bounds(left + 122, top + 206, 70, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.profile.menu"),
                        button -> minecraft.setScreen(new OrePilotBlockPickerScreen(this, true)))
                .bounds(left + 196, top + 206, 70, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.profile.crosshair"),
                        button -> {
                            AutomationController.INSTANCE.addBlacklistFromCrosshair();
                            rebuildWidgets();
                        })
                .bounds(left + 270, top + 206, 80, 20).build());

        addRemoveButtons(profile.oreTargets, false, left, top + 246);
        addRemoveButtons(profile.oreBlacklist, true, left + 178, top + 246);

        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> saveAndClose())
                .bounds(left + 62, top + 330, 120, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(left + 190, top + 330, 120, 20).build());
    }

    private EditBox numericBox(int x, int y, int value) {
        EditBox box = new EditBox(font, x, y, 120, 20, Component.empty());
        box.setValue(Integer.toString(value));
        box.setFilter(text -> text.length() <= 4 && (text.isEmpty() || text.matches("-?\\d+")));
        addRenderableWidget(box);
        return box;
    }

    private EditBox textBox(int x, int y, int width, String hintKey) {
        EditBox box = new EditBox(font, x, y, width, 20, Component.empty());
        box.setHint(Component.translatable(hintKey));
        addRenderableWidget(box);
        return box;
    }

    private void addRemoveButtons(List<String> values, boolean blacklist, int left, int y) {
        int visible = Math.min(values.size(), 4);
        for (int index = 0; index < visible; index++) {
            String value = values.get(index);
            int row = y + index * 18;
            addRenderableWidget(Button.builder(Component.literal("x"),
                            button -> {
                                if (blacklist) {
                                    AutomationController.INSTANCE.removeBlacklist(value);
                                } else {
                                    AutomationController.INSTANCE.removeOre(value);
                                }
                                rebuildWidgets();
                            })
                    .bounds(left + 158, row - 2, 18, 16).build());
        }
    }

    private void addTarget(boolean blacklist) {
        EditBox input = blacklist ? blacklistInput : targetInput;
        String value = input.getValue().trim();
        if (value.isEmpty()) {
            validationMessage = Component.translatable("screen.orepilot.profile.empty_target")
                    .withStyle(ChatFormatting.RED);
            return;
        }
        if (blacklist) {
            AutomationController.INSTANCE.addBlacklist(value);
        } else {
            AutomationController.INSTANCE.addOre(value);
        }
        input.setValue("");
        validationMessage = Component.empty();
        rebuildWidgets();
    }

    private void switchProfile(String dimension, String name) {
        saveHeightFieldsSilently();
        if (!MiningProfileStore.activate(dimension, name)) {
            validationMessage = Component.translatable("screen.orepilot.profile.switch_failed")
                    .withStyle(ChatFormatting.RED);
            return;
        }
        rebuildWidgets();
    }

    private void createProfile(String dimension) {
        if (!MiningProfileStore.create(dimension, newProfileInput.getValue())) {
            validationMessage = Component.translatable("screen.orepilot.profile.create_failed")
                    .withStyle(ChatFormatting.RED);
            return;
        }
        validationMessage = Component.empty();
        rebuildWidgets();
    }

    private void deleteProfile(String dimension, String name) {
        if (!MiningProfileStore.delete(dimension, name)) {
            validationMessage = Component.translatable("screen.orepilot.profile.delete_failed")
                    .withStyle(ChatFormatting.RED);
            return;
        }
        validationMessage = Component.empty();
        rebuildWidgets();
    }

    private void saveHeightFieldsSilently() {
        try {
            int minimum = Integer.parseInt(minY.getValue());
            int maximum = Integer.parseInt(maxY.getValue());
            int torches = Integer.parseInt(minimumTorches.getValue());
            int food = Integer.parseInt(minimumFood.getValue());
            if (minimum >= -64 && minimum <= 320 && maximum >= -64 && maximum <= 320
                    && torches >= 0 && torches <= 256 && food >= 0 && food <= 256) {
                MiningProfile profile = AutomationController.INSTANCE.currentProfile();
                profile.minY = Math.min(minimum, maximum);
                profile.maxY = Math.max(minimum, maximum);
                profile.minimumTorchCount = torches;
                profile.stopWhenTargetsExhausted = stopWhenTargetsExhausted;
                profile.autoResupplyTools = autoResupplyTools;
                profile.autoResupplyTorches = autoResupplyTorches;
                profile.autoResupplyFood = autoResupplyFood;
                profile.autoResupplyWater = autoResupplyWater;
                profile.minimumFoodCount = food;
                MiningProfileStore.save();
            }
        } catch (NumberFormatException ignored) {
            // The final save reports invalid input to the player.
        }
    }

    private void saveAndClose() {
        try {
            int minimum = Integer.parseInt(minY.getValue());
            int maximum = Integer.parseInt(maxY.getValue());
            int torches = Integer.parseInt(minimumTorches.getValue());
            int food = Integer.parseInt(minimumFood.getValue());
            if (minimum < -64 || minimum > 320 || maximum < -64 || maximum > 320
                    || torches < 0 || torches > 256 || food < 0 || food > 256) {
                validationMessage = Component.translatable("screen.orepilot.profile.invalid_height")
                        .withStyle(ChatFormatting.RED);
                return;
            }
            MiningProfile profile = AutomationController.INSTANCE.currentProfile();
            profile.minY = Math.min(minimum, maximum);
            profile.maxY = Math.max(minimum, maximum);
            profile.minimumTorchCount = torches;
            profile.stopWhenTargetsExhausted = stopWhenTargetsExhausted;
            profile.autoResupplyTools = autoResupplyTools;
            profile.autoResupplyTorches = autoResupplyTorches;
            profile.autoResupplyFood = autoResupplyFood;
            profile.autoResupplyWater = autoResupplyWater;
            profile.minimumFoodCount = food;
            MiningProfileStore.save();
            onClose();
        } catch (NumberFormatException invalidNumber) {
            validationMessage = Component.translatable("screen.orepilot.invalid_number")
                    .withStyle(ChatFormatting.RED);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);

        MiningProfile profile = AutomationController.INSTANCE.currentProfile();
        int left = width / 2 - 175;
        int top = Math.max(8, height / 2 - 155);
        graphics.drawCenteredString(font, title, width / 2, top - 12, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.profile.dimension",
                profile.dimension == null ? "-" : profile.dimension), left, top + 4, 0xD0D0D0);
        graphics.drawString(font, Component.translatable("screen.orepilot.profile.min_y"),
                left, top + 58, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.profile.max_y"),
                left + 140, top + 58, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.profile.minimum_torches"),
                left, top + 110, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.profile.minimum_food"),
                left + 190, top + 110, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.profile.targets"),
                left, top + 122, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.profile.blacklist"),
                left, top + 192, 0xFFFFFF);

        drawValues(graphics, profile.oreTargets, left, top + 246);
        drawValues(graphics, profile.oreBlacklist, left + 178, top + 246);
        graphics.drawCenteredString(font, validationMessage, width / 2, top + 318, 0xFF5555);
    }

    private void drawValues(GuiGraphics graphics, List<String> values, int left, int y) {
        int visible = Math.min(values.size(), 4);
        for (int index = 0; index < visible; index++) {
            String value = font.plainSubstrByWidth(values.get(index), 150);
            graphics.drawString(font, Component.literal(value), left, y + index * 18, 0xD0D0D0);
        }
        if (values.size() > visible) {
            graphics.drawString(font, Component.translatable("screen.orepilot.profile.more",
                    values.size() - visible), left, y + visible * 18, 0x888888);
        }
    }

    public void refreshProfileWidgets() {
        rebuildWidgets();
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}

package com.example.orepilot.client;

import com.example.orepilot.config.MiningProfile;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.List;

public final class OrePilotMiningProfileScreen extends Screen {
    private final Screen parent;
    private EditBox minY;
    private EditBox maxY;
    private EditBox targetInput;
    private EditBox blacklistInput;
    private Component validationMessage = Component.empty();

    public OrePilotMiningProfileScreen(Screen parent) {
        super(Component.translatable("screen.orepilot.profile.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        MiningProfile profile = AutomationController.INSTANCE.currentProfile();
        int left = width / 2 - 175;
        int top = Math.max(18, height / 2 - 158);

        minY = numericBox(left + 118, top + 24, profile.minY);
        maxY = numericBox(left + 258, top + 24, profile.maxY);
        targetInput = textBox(left, top + 72, 178, "screen.orepilot.profile.target_hint");
        blacklistInput = textBox(left, top + 128, 178, "screen.orepilot.profile.blacklist_hint");

        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.profile.add"),
                        button -> addTarget(false))
                .bounds(left + 184, top + 72, 82, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.profile.crosshair"),
                        button -> AutomationController.INSTANCE.addOreFromCrosshair())
                .bounds(left + 270, top + 72, 80, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.profile.add"),
                        button -> addTarget(true))
                .bounds(left + 184, top + 128, 82, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.profile.crosshair"),
                        button -> AutomationController.INSTANCE.addBlacklistFromCrosshair())
                .bounds(left + 270, top + 128, 80, 20).build());

        addRemoveButtons(profile.oreTargets, false, left, top + 174);
        addRemoveButtons(profile.oreBlacklist, true, left + 178, top + 174);

        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> saveAndClose())
                .bounds(left + 62, top + 292, 120, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(left + 190, top + 292, 120, 20).build());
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
        int visible = Math.min(values.size(), 5);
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

    private void saveAndClose() {
        try {
            int minimum = Integer.parseInt(minY.getValue());
            int maximum = Integer.parseInt(maxY.getValue());
            if (minimum < -64 || minimum > 320 || maximum < -64 || maximum > 320) {
                validationMessage = Component.translatable("screen.orepilot.profile.invalid_height")
                        .withStyle(ChatFormatting.RED);
                return;
            }
            AutomationController.INSTANCE.setMiningHeight(minimum, maximum);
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
        int top = Math.max(18, height / 2 - 158);
        graphics.drawCenteredString(font, title, width / 2, top - 12, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.profile.dimension",
                profile.dimension == null ? "-" : profile.dimension), left, top + 4, 0xD0D0D0);
        graphics.drawString(font, Component.translatable("screen.orepilot.profile.min_y"),
                left, top + 30, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.profile.max_y"),
                left + 140, top + 30, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.profile.targets"),
                left, top + 58, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.profile.blacklist"),
                left + 178, top + 114, 0xFFFFFF);

        drawValues(graphics, profile.oreTargets, left, top + 174);
        drawValues(graphics, profile.oreBlacklist, left + 178, top + 174);
        graphics.drawCenteredString(font, validationMessage, width / 2, top + 274, 0xFF5555);
    }

    private void drawValues(GuiGraphics graphics, List<String> values, int left, int y) {
        int visible = Math.min(values.size(), 5);
        for (int index = 0; index < visible; index++) {
            String value = font.plainSubstrByWidth(values.get(index), 150);
            graphics.drawString(font, Component.literal(value), left, y + index * 18, 0xD0D0D0);
        }
        if (values.size() > visible) {
            graphics.drawString(font, Component.translatable("screen.orepilot.profile.more",
                    values.size() - visible), left, y + visible * 18, 0x888888);
        }
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}

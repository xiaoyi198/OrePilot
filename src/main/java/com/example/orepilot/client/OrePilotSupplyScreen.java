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

public final class OrePilotSupplyScreen extends Screen {
    private final Screen parent;
    private EditBox minimumFood;
    private EditBox itemInput;
    private EditBox minimumCount;
    private boolean autoResupplyTools;
    private boolean autoResupplyFood;
    private Component validationMessage = Component.empty();

    public OrePilotSupplyScreen(Screen parent) {
        super(Component.translatable("screen.orepilot.supplies.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        MiningProfile profile = AutomationController.INSTANCE.currentProfile();
        int left = width / 2 - 160;
        int top = Math.max(16, height / 2 - 125);

        autoResupplyTools = profile.autoResupplyTools;
        autoResupplyFood = profile.autoResupplyFood;

        addRenderableWidget(CycleButton.onOffBuilder(autoResupplyTools)
                .create(left, top + 28, 120, 20,
                        Component.translatable("screen.orepilot.profile.auto_tools"),
                        (button, value) -> autoResupplyTools = value));
        addRenderableWidget(CycleButton.onOffBuilder(autoResupplyFood)
                .create(left + 128, top + 28, 120, 20,
                        Component.translatable("screen.orepilot.profile.auto_food"),
                        (button, value) -> autoResupplyFood = value));

        minimumFood = numericBox(left, top + 82, profile.minimumFoodCount);

        itemInput = new EditBox(font, left, top + 122, 190, 20, Component.empty());
        itemInput.setHint(Component.translatable("screen.orepilot.supplies.item_hint"));
        itemInput.setMaxLength(128);
        addRenderableWidget(itemInput);
        addRenderableWidget(Button.builder(Component.translatable("screen.orepilot.supplies.add"),
                        button -> addItem())
                .bounds(left + 198, top + 122, 82, 20).build());

        minimumCount = numericBox(left + 198, top + 160, profile.minimumCustomSupplyCount);
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> saveAndClose())
                .bounds(left + 35, top + 286, 120, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(left + 165, top + 286, 120, 20).build());

        addRemoveButtons(profile.customSupplyItems, left, top + 208);
    }

    private EditBox numericBox(int x, int y, int value) {
        EditBox box = new EditBox(font, x, y, 82, 20, Component.empty());
        box.setValue(Integer.toString(value));
        box.setFilter(text -> text.length() <= 3 && (text.isEmpty() || text.matches("\\d+")));
        addRenderableWidget(box);
        return box;
    }

    private void addItem() {
        if (!saveDraft()) {
            validationMessage = Component.translatable("screen.orepilot.supplies.invalid_minimum")
                    .withStyle(ChatFormatting.RED);
            return;
        }
        String value = itemInput.getValue().trim();
        if (value.isEmpty()) {
            validationMessage = Component.translatable("screen.orepilot.supplies.empty_item")
                    .withStyle(ChatFormatting.RED);
            return;
        }
        MiningProfile before = AutomationController.INSTANCE.currentProfile();
        int oldSize = before.customSupplyItems.size();
        AutomationController.INSTANCE.addCustomSupply(value);
        MiningProfile after = AutomationController.INSTANCE.currentProfile();
        if (after.customSupplyItems.size() > oldSize) {
            itemInput.setValue("");
            validationMessage = Component.empty();
            rebuildWidgets();
        } else {
            validationMessage = Component.translatable("screen.orepilot.supplies.invalid_item")
                    .withStyle(ChatFormatting.RED);
        }
    }

    private void addRemoveButtons(List<String> values, int left, int y) {
        int visible = Math.min(values.size(), 4);
        for (int index = 0; index < visible; index++) {
            String value = values.get(index);
            int row = y + index * 18;
            addRenderableWidget(Button.builder(Component.literal("x"),
                            button -> {
                                AutomationController.INSTANCE.removeCustomSupply(value);
                                rebuildWidgets();
                            })
                    .bounds(left + 262, row - 2, 18, 16).build());
        }
    }

    private void saveAndClose() {
        if (!saveDraft()) {
            validationMessage = Component.translatable("screen.orepilot.supplies.invalid_minimum")
                    .withStyle(ChatFormatting.RED);
            return;
        }
        onClose();
    }

    private boolean saveDraft() {
        try {
            int food = Integer.parseInt(minimumFood.getValue());
            int custom = Integer.parseInt(minimumCount.getValue());
            if (food < 0 || food > 256 || custom < 1 || custom > 256) {
                return false;
            }
            MiningProfile profile = AutomationController.INSTANCE.currentProfile();
            profile.autoResupplyTools = autoResupplyTools;
            profile.autoResupplyFood = autoResupplyFood;
            profile.minimumFoodCount = food;
            profile.minimumCustomSupplyCount = custom;
            MiningProfileStore.save();
            return true;
        } catch (NumberFormatException invalidNumber) {
            return false;
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);

        MiningProfile profile = AutomationController.INSTANCE.currentProfile();
        int left = width / 2 - 160;
        int top = Math.max(16, height / 2 - 125);
        graphics.drawCenteredString(font, title, width / 2, top - 14, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.supplies.profile"),
                left, top + 12, 0xD0D0D0);
        graphics.drawString(font, Component.translatable("screen.orepilot.profile.minimum_food"),
                left, top + 70, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.supplies.item"),
                left, top + 112, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.supplies.minimum"),
                left, top + 150, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.supplies.configured"),
                left, top + 188, 0xFFFFFF);
        drawValues(graphics, profile.customSupplyItems, left, top + 210);
        graphics.drawCenteredString(font, validationMessage, width / 2, top + 268, 0xFF5555);
    }

    private void drawValues(GuiGraphics graphics, List<String> values, int left, int y) {
        int visible = Math.min(values.size(), 8);
        for (int index = 0; index < visible; index++) {
            graphics.drawString(font, Component.literal(
                    font.plainSubstrByWidth(values.get(index), 250)), left, y + index * 18, 0xD0D0D0);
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

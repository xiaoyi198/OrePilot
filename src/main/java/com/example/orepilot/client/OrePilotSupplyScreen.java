package com.example.orepilot.client;

import com.example.orepilot.config.MiningProfile;
import com.example.orepilot.config.MiningProfileStore;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.registries.ForgeRegistries;

final class OrePilotSupplyScreen extends Screen {
    private static final String KEY = "screen.orepilot.supplies.";
    private final Screen parent;
    private final MiningProfile original, draft;
    private EditBox minimumFood, minimumCount, item;
    private Component error = Component.empty();
    private int x, y, w, page;

    OrePilotSupplyScreen(Screen parent) {
        super(Component.translatable(KEY + "title"));
        this.parent = parent;
        original = AutomationController.INSTANCE.currentProfile();
        draft = original.copy(original.name);
    }

    @Override
    protected void init() {
        w = Math.min(360, width - 20);
        x = (width - w) / 2;
        y = (height - 224) / 2;
        int half = w / 2;
        addRenderableWidget(
                CycleButton.onOffBuilder(draft.autoResupplyTools)
                        .create(
                                x,
                                y + 16,
                                half - 2,
                                20,
                                Component.translatable("screen.orepilot.profile.auto_tools"),
                                (b, v) -> draft.autoResupplyTools = v));
        addRenderableWidget(
                CycleButton.onOffBuilder(draft.autoResupplyFood)
                        .create(
                                x + half + 2,
                                y + 16,
                                half - 2,
                                20,
                                Component.translatable("screen.orepilot.profile.auto_food"),
                                (b, v) -> draft.autoResupplyFood = v));
        minimumFood = box(x + half - 46, y + 41, 42, Integer.toString(draft.minimumFoodCount), 3);
        minimumCount =
                box(x + w - 44, y + 41, 42, Integer.toString(draft.minimumCustomSupplyCount), 3);
        item = box(x + 1, y + 66, w - 112, "", 256);
        item.setHint(Component.translatable(KEY + "item_hint"));
        button(Component.translatable(KEY + "add"), x + w - 105, y + 65, 51, this::add);
        button(
                Component.translatable(KEY + "held"),
                x + w - 52,
                y + 65,
                52,
                () -> {
                    var stack = minecraft.player.getMainHandItem();
                    if (!stack.isEmpty()) {
                        item.setValue(
                                String.valueOf(ForgeRegistries.ITEMS.getKey(stack.getItem())));
                        add();
                    }
                });
        page = Math.min(page, Math.max(0, (draft.customSupplyItems.size() - 1) / 4));
        button(
                                Component.literal("<"),
                                x + w - 46,
                                y + 88,
                                22,
                                () -> {
                                    if (page > 0 && validateFields()) {
                                        page--;
                                        rebuildWidgets();
                                    }
                                })
                        .active =
                page > 0;
        button(
                                Component.literal(">"),
                                x + w - 22,
                                y + 88,
                                22,
                                () -> {
                                    if (validateFields()) {
                                        page++;
                                        rebuildWidgets();
                                    }
                                })
                        .active =
                (page + 1) * 4 < draft.customSupplyItems.size();
        for (int i = 0; i < 4 && page * 4 + i < draft.customSupplyItems.size(); i++) {
            int index = page * 4 + i;
            var value = draft.customSupplyItems.get(index);
            addRenderableWidget(
                    Button.builder(
                                    Component.literal(
                                            "−  " + font.plainSubstrByWidth(value, w - 20)),
                                    b -> {
                                        if (!validateFields()) return;
                                        draft.customSupplyItems.remove(index);
                                        rebuildWidgets();
                                    })
                            .bounds(x, y + 111 + i * 18, w, 17)
                            .build());
        }
        button(CommonComponents.GUI_DONE, x, y + 202, half - 2, this::save);
        button(CommonComponents.GUI_CANCEL, x + half + 2, y + 202, half - 2, this::onClose);
    }

    private EditBox box(int left, int top, int size, String value, int limit) {
        var box = new EditBox(font, left, top, size, 18, Component.empty());
        box.setMaxLength(limit);
        box.setValue(value);
        return addRenderableWidget(box);
    }

    private Button button(Component label, int left, int top, int size, Runnable action) {
        return addRenderableWidget(
                Button.builder(label, b -> action.run()).bounds(left, top, size, 20).build());
    }

    private boolean validateFields() {
        try {
            int food = Integer.parseInt(minimumFood.getValue());
            int count = Integer.parseInt(minimumCount.getValue());
            if (food >= 0 && food <= 256 && count >= 1 && count <= 256) {
                draft.minimumFoodCount = food;
                draft.minimumCustomSupplyCount = count;
                error = Component.empty();
                return true;
            }
        } catch (NumberFormatException ignored) {
        }
        error = Component.translatable(KEY + "invalid_minimum");
        return false;
    }

    private void add() {
        if (!validateFields()) return;
        var id =
                Targets.id(item.getValue())
                        .filter(ForgeRegistries.ITEMS::containsKey)
                        .filter(
                                v ->
                                        ForgeRegistries.ITEMS.getValue(v)
                                                != net.minecraft.world.item.Items.AIR);
        if (id.isEmpty() || draft.customSupplyItems.contains(id.get().toString())) {
            error = Component.translatable(KEY + "invalid_item");
            return;
        }
        draft.customSupplyItems.add(id.get().toString());
        page = (draft.customSupplyItems.size() - 1) / 4;
        rebuildWidgets();
    }

    private void save() {
        if (!validateFields()) return;
        if (original != AutomationController.INSTANCE.currentProfile()) {
            onClose();
            return;
        }
        original.minimumFoodCount = draft.minimumFoodCount;
        original.minimumCustomSupplyCount = draft.minimumCustomSupplyCount;
        original.customSupplyItems = draft.customSupplyItems;
        original.autoResupplyFood = draft.autoResupplyFood;
        original.autoResupplyTools = draft.autoResupplyTools;
        MiningProfileStore.save();
        onClose();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        g.fill(x - 5, y - 5, x + w + 5, y + 227, 0xEF101922);
        g.drawCenteredString(font, title, width / 2, y + 2, 0xFF69E3C1);
        g.drawString(
                font,
                Component.translatable("screen.orepilot.profile.minimum_food"),
                x,
                y + 46,
                0xFFDBE6EC);
        g.drawString(
                font, Component.translatable(KEY + "minimum"), x + w / 2 + 2, y + 46, 0xFFDBE6EC);
        g.drawString(
                font,
                Component.translatable(KEY + "configured").append(" · " + (page + 1)),
                x,
                y + 94,
                0xFFDBE6EC);
        g.drawCenteredString(font, error, width / 2, y + 188, 0xFFFF977A);
        super.render(g, mx, my, partial);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}

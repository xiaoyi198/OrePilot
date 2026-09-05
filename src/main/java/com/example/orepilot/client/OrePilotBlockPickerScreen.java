package com.example.orepilot.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class OrePilotBlockPickerScreen extends Screen {
    private final Screen parent;
    private final boolean blacklist;
    private final List<String> allValues = new ArrayList<>();
    private final List<Button> resultButtons = new ArrayList<>();
    private EditBox search;
    private Button previousPage;
    private Button nextPage;
    private int page;

    public OrePilotBlockPickerScreen(Screen parent, boolean blacklist) {
        super(Component.translatable(blacklist
                ? "screen.orepilot.picker.blacklist_title"
                : "screen.orepilot.picker.target_title"));
        this.parent = parent;
        this.blacklist = blacklist;
    }

    @Override
    protected void init() {
        int left = width / 2 - 175;
        int top = Math.max(20, height / 2 - 130);
        collectValues();

        search = new EditBox(font, left, top, 260, 20, Component.empty());
        search.setHint(Component.translatable("screen.orepilot.picker.search_hint"));
        search.setResponder(value -> {
            page = 0;
            refreshResults();
        });
        addRenderableWidget(search);

        previousPage = Button.builder(Component.literal("<"), button -> {
                    page = Math.max(0, page - 1);
                    refreshResults();
                })
                .bounds(left + 266, top, 38, 20).build();
        nextPage = Button.builder(Component.literal(">"), button -> {
                    page++;
                    refreshResults();
                })
                .bounds(left + 308, top, 38, 20).build();
        addRenderableWidget(previousPage);
        addRenderableWidget(nextPage);

        for (int index = 0; index < 10; index++) {
            Button result = Button.builder(Component.empty(),
                            button -> chooseValue(resultButtons.indexOf(button)))
                    .bounds(left, top + 28 + index * 22, 346, 20).build();
            resultButtons.add(result);
            addRenderableWidget(result);
        }

        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
                .bounds(left + 113, top + 258, 120, 20).build());
        refreshResults();
    }

    private void collectValues() {
        ForgeRegistries.BLOCKS.getEntries().stream()
                .map(entry -> entry.getKey().toString())
                .forEach(allValues::add);
        ForgeRegistries.BLOCKS.tags().getTagNames()
                .map(TagKey::location)
                .map(location -> "#" + location)
                .forEach(allValues::add);
        allValues.sort(Comparator.naturalOrder());
    }

    private void refreshResults() {
        if (search == null) {
            return;
        }
        String query = search.getValue().trim().toLowerCase(Locale.ROOT);
        List<String> filtered = allValues.stream()
                .filter(value -> query.isEmpty() || value.toLowerCase(Locale.ROOT).contains(query))
                .toList();
        int maxPage = Math.max(0, (filtered.size() - 1) / 10);
        page = Math.min(page, maxPage);
        int start = page * 10;
        for (int index = 0; index < resultButtons.size(); index++) {
            Button button = resultButtons.get(index);
            int valueIndex = start + index;
            if (valueIndex < filtered.size()) {
                button.setMessage(Component.literal(filtered.get(valueIndex)));
                button.visible = true;
                button.active = true;
            } else {
                button.setMessage(Component.empty());
                button.visible = false;
                button.active = false;
            }
        }
        previousPage.active = page > 0;
        nextPage.active = page < maxPage;
    }

    private void chooseValue(int visibleIndex) {
        String query = search.getValue().trim().toLowerCase(Locale.ROOT);
        List<String> filtered = allValues.stream()
                .filter(value -> query.isEmpty() || value.toLowerCase(Locale.ROOT).contains(query))
                .toList();
        int valueIndex = page * 10 + visibleIndex;
        if (valueIndex < 0 || valueIndex >= filtered.size()) {
            return;
        }
        if (blacklist) {
            AutomationController.INSTANCE.addBlacklist(filtered.get(valueIndex));
        } else {
            AutomationController.INSTANCE.addOre(filtered.get(valueIndex));
        }
        if (parent instanceof OrePilotMiningProfileScreen profileScreen) {
            profileScreen.refreshProfileWidgets();
        }
        onClose();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = width / 2 - 175;
        int top = Math.max(20, height / 2 - 130);
        graphics.drawCenteredString(font, title, width / 2, top - 14, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.orepilot.picker.page",
                page + 1), left, top + 252, 0xAAAAAA);
    }

    @Override
    public void onClose() {
        if (minecraft != null) {
            minecraft.setScreen(parent);
        }
    }
}

package com.example.orepilot.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

final class OrePilotBlockPickerScreen extends Screen {
    private record Choice(String id, String label, String search) {
        Choice(String id, String label) {
            this(id, label, (id + " " + label).toLowerCase(Locale.ROOT));
        }
    }

    private final OrePilotMiningProfileScreen parent;
    private final List<Choice> entries = new ArrayList<>();
    private List<Choice> matches;
    private final List<Button> rows = new ArrayList<>();
    private int x, y, w, page;
    private Button prev, next;
    private EditBox search;
    private static final int SIZE = 7;

    OrePilotBlockPickerScreen(OrePilotMiningProfileScreen parent, boolean blacklist) {
        super(
                Component.translatable(
                        "screen.orepilot.picker."
                                + (blacklist ? "blacklist_title" : "target_title")));
        this.parent = parent;
        ForgeRegistries.BLOCKS
                .tags()
                .getTagNames()
                .forEach(
                        key -> {
                            String id = "#" + key.location();
                            entries.add(new Choice(id, id));
                        });
        ForgeRegistries.BLOCKS
                .getEntries()
                .forEach(
                        entry -> {
                            var block = entry.getValue();
                            var state = block.defaultBlockState();
                            if (!state.isAir()
                                    && !state.hasBlockEntity()
                                    && state.getFluidState().isEmpty()) {
                                String id = entry.getKey().location().toString();
                                entries.add(
                                        new Choice(id, block.getName().getString() + "   " + id));
                            }
                        });
        entries.sort(Comparator.comparing(Choice::id));
        matches = entries;
    }

    @Override
    protected void init() {
        x = Math.max(10, (width - 390) / 2);
        w = width - 2 * x;
        y = (height - 222) / 2;
        String query = search == null ? "" : search.getValue();
        rows.clear();
        search =
                addRenderableWidget(
                        new EditBox(font, x + 1, y + 16, w - 63, 18, Component.empty()));
        search.setMaxLength(256);
        search.setHint(Component.translatable("screen.orepilot.picker.search_hint"));
        search.setValue(query);
        prev =
                addRenderableWidget(
                        Button.builder(
                                        Component.literal("<"),
                                        b -> {
                                            page--;
                                            refresh();
                                        })
                                .bounds(x + w - 58, y + 15, 28, 20)
                                .build());
        next =
                addRenderableWidget(
                        Button.builder(
                                        Component.literal(">"),
                                        b -> {
                                            page++;
                                            refresh();
                                        })
                                .bounds(x + w - 28, y + 15, 28, 20)
                                .build());
        for (int i = 0; i < SIZE; i++) {
            int row = i;
            rows.add(
                    addRenderableWidget(
                            Button.builder(
                                            Component.empty(),
                                            b -> {
                                                parent.addTarget(
                                                        matches.get(page * SIZE + row).id());
                                                onClose();
                                            })
                                    .bounds(x, y + 39 + i * 22, w, 20)
                                    .build()));
        }
        addRenderableWidget(
                Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                        .bounds(x + w - 105, y + 200, 105, 20)
                        .build());
        search.setResponder(
                text -> {
                    String term = text.trim().toLowerCase(Locale.ROOT);
                    matches =
                            term.isEmpty()
                                    ? entries
                                    : entries.stream()
                                            .filter(v -> v.search().contains(term))
                                            .toList();
                    page = 0;
                    refresh();
                });
        refresh();
        setInitialFocus(search);
    }

    private void refresh() {
        prev.active = page > 0;
        next.active = (page + 1) * SIZE < matches.size();
        for (int i = 0; i < rows.size(); i++) {
            int index = page * SIZE + i;
            Button b = rows.get(i);
            b.visible = b.active = index < matches.size();
            if (b.visible) {
                var choice = matches.get(index);
                b.setMessage(Component.literal(font.plainSubstrByWidth(choice.label(), w - 18)));
                b.setTooltip(Tooltip.create(Component.literal(choice.id())));
            }
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        g.fill(x - 5, y - 5, x + w + 5, y + 225, 0xEF101922);
        g.drawCenteredString(font, title, width / 2, y + 1, 0xFF69E3C1);
        g.drawString(
                font,
                Component.translatable(
                        "screen.orepilot.profile.page",
                        page + 1,
                        Math.max(1, (matches.size() + SIZE - 1) / SIZE),
                        matches.size()),
                x,
                y + 206,
                0xFFDBE6EC);
        super.render(g, mx, my, partial);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}

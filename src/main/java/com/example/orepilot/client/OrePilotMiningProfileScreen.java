package com.example.orepilot.client;

import com.example.orepilot.config.MiningProfile;
import com.example.orepilot.config.MiningProfileStore;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;

final class OrePilotMiningProfileScreen extends Screen {
    private static final String KEY = "screen.orepilot.profile.";
    private static final AutomationController CONTROL = AutomationController.INSTANCE;
    private final Screen parent;
    private MiningProfile source, draft;
    private int x, y, w, page;
    private boolean blacklist;
    private EditBox name, input, min, max, duration;
    private Component error = Component.empty();

    OrePilotMiningProfileScreen(Screen parent) {
        super(Component.translatable(KEY + "title"));
        this.parent = parent;
        load();
    }

    private void load() {
        source = CONTROL.currentProfile();
        draft = source.copy(source.name);
        page = 0;
        error = Component.empty();
    }

    private List<String> values() {
        return blacklist ? draft.oreBlacklist : draft.oreTargets;
    }

    private Component label(String name) {
        return Component.translatable(KEY + name);
    }

    @Override
    protected void init() {
        x = Math.max(10, (width - 386) / 2);
        w = width - 2 * x;
        y = (height - 226) / 2;
        var names = MiningProfileStore.list(source.dimension).stream().map(p -> p.name).toList();
        addRenderableWidget(
                CycleButton.<String>builder(Component::literal)
                        .withValues(names)
                        .withInitialValue(source.name)
                        .displayOnlyValue()
                        .create(
                                x,
                                y + 15,
                                w - 205,
                                20,
                                label("active"),
                                (b, v) -> {
                                    if (!save()
                                            || !MiningProfileStore.activate(source.dimension, v)) {
                                        b.setValue(source.name);
                                        return;
                                    }
                                    load();
                                    rebuildWidgets();
                                }));
        name = field(x + w - 200, y + 16, 88, "", 40);
        name.setHint(label("new_name_hint"));
        button(
                label("create"),
                x + w - 108,
                y + 15,
                52,
                () -> {
                    if (!save()) return;
                    if (!MiningProfileStore.create(source.dimension, name.getValue()))
                        error = label("create_failed");
                    else {
                        load();
                        rebuildWidgets();
                    }
                });
        button(
                label("delete"),
                x + w - 54,
                y + 15,
                54,
                () -> {
                    if (names.size() < 2) {
                        error = label("delete_failed");
                        return;
                    }
                    minecraft.setScreen(
                            new ConfirmScreen(
                                    ok -> {
                                        if (ok
                                                && CONTROL.currentProfile() == source
                                                && MiningProfileStore.delete(
                                                        source.dimension, source.name)) load();
                                        minecraft.setScreen(this);
                                    },
                                    label("delete"),
                                    Component.translatable(KEY + "delete_confirm", source.name)));
                });
        min = field(x + 40, y + 40, 44, Integer.toString(draft.minY), 4);
        max = field(x + 131, y + 40, 44, Integer.toString(draft.maxY), 4);
        duration = field(x + w - 48, y + 40, 47, Integer.toString(draft.durationMinutes), 4);
        addRenderableWidget(
                CycleButton.onOffBuilder(draft.stopWhenTargetsExhausted)
                        .create(
                                x,
                                y + 62,
                                w / 2 - 2,
                                20,
                                label("stop_when_complete"),
                                (b, v) -> draft.stopWhenTargetsExhausted = v));
        addRenderableWidget(
                CycleButton.<HarvestMode>builder(MiningJob::label)
                        .withValues(
                                HarvestMode.AUTO,
                                HarvestMode.SILK,
                                HarvestMode.FORTUNE,
                                HarvestMode.PLAIN)
                        .withInitialValue(HarvestRules.parse(draft.harvestMode))
                        .create(
                                x + w / 2 + 2,
                                y + 62,
                                w - w / 2 - 2,
                                20,
                                label("tool"),
                                (b, mode) -> draft.harvestMode = mode.name()));
        button(
                label(blacklist ? "blacklist" : "targets").copy().append(" ↔"),
                x,
                y + 85,
                w - 105,
                () -> {
                    if (!fields()) return;
                    blacklist = !blacklist;
                    page = 0;
                    rebuildWidgets();
                });
        button(
                label("menu"),
                x + w - 102,
                y + 85,
                50,
                () -> {
                    if (fields())
                        minecraft.setScreen(new OrePilotBlockPickerScreen(this, blacklist));
                });
        button(
                label("crosshair"),
                x + w - 50,
                y + 85,
                50,
                () -> {
                    if (minecraft.hitResult instanceof net.minecraft.world.phys.BlockHitResult hit
                            && hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
                        addTarget(
                                String.valueOf(
                                        ForgeRegistries.BLOCKS.getKey(
                                                minecraft
                                                        .level
                                                        .getBlockState(hit.getBlockPos())
                                                        .getBlock())));
                    } else error = Component.translatable("message.orepilot.no_block_targeted");
                });
        input = field(x + 1, y + 109, w - 104, "", 256);
        input.setHint(label("target_hint"));
        button(label("add"), x + w - 100, y + 108, 50, () -> addTarget(input.getValue()));
        page = Math.max(0, Math.min(page, (values().size() - 1) / 4));
        button(Component.literal("<"), x + w - 48, y + 108, 23, () -> changePage(-1)).active =
                page > 0;
        button(Component.literal(">"), x + w - 23, y + 108, 23, () -> changePage(1)).active =
                (page + 1) * 4 < values().size();
        for (int i = 0; i < 4 && page * 4 + i < values().size(); i++) {
            String id = values().get(page * 4 + i);
            int left = x + (i % 2) * (w / 2 + 1);
            addRenderableWidget(
                    Button.builder(
                                    Component.literal(
                                            "− " + font.plainSubstrByWidth(id, w / 2 - 20)),
                                    b -> {
                                        if (fields()) {
                                            values().remove(id);
                                            rebuildWidgets();
                                        }
                                    })
                            .tooltip(Tooltip.create(Component.literal(id)))
                            .bounds(left, y + 133 + i / 2 * 21, w / 2 - 2, 20)
                            .build());
        }
        button(label("memory"), x + w - 84, y + 177, 84, this::memory).active = !CONTROL.running();
        button(
                CommonComponents.GUI_DONE,
                x,
                y + 203,
                w / 2 - 2,
                () -> {
                    if (save()) onClose();
                });
        button(CommonComponents.GUI_CANCEL, x + w / 2 + 2, y + 203, w / 2 - 2, this::onClose);
    }

    private void memory() {
        if (!fields() || CONTROL.running()) return;
        try {
            var atlas = new MiningAtlas(CONTROL.world(), draft, Targets.resolve(draft));
            var m = atlas.memory;
            minecraft.setScreen(
                    new ConfirmScreen(
                            clear -> {
                                if (clear && !atlas.clear()) error = label("memory_error");
                                minecraft.setScreen(this);
                            },
                            label("memory"),
                            Component.translatable(
                                    KEY + "memory_summary",
                                    m.sites(),
                                    m.sections(),
                                    m.cleared(),
                                    m.steps()),
                            label("forget"),
                            CommonComponents.GUI_BACK));
        } catch (TaskFailure problem) {
            error = problem.reason;
        }
    }

    private void changePage(int delta) {
        if (fields()) {
            page += delta;
            rebuildWidgets();
        }
    }

    void addTarget(String value) {
        if (!fields()) return;
        var target = Targets.normalize(value);
        if (target.isEmpty()) {
            error = Component.translatable("message.orepilot.invalid_target", value);
            return;
        }
        if (!values().contains(target.get())) values().add(target.get());
        page = values().indexOf(target.get()) / 4;
        rebuildWidgets();
    }

    private EditBox field(int left, int top, int size, String value, int length) {
        var field = new EditBox(font, left, top, size, 18, Component.empty());
        field.setMaxLength(length);
        field.setValue(value);
        return addRenderableWidget(field);
    }

    private Button button(Component text, int left, int top, int size, Runnable action) {
        return addRenderableWidget(
                Button.builder(text, b -> action.run()).bounds(left, top, size, 20).build());
    }

    private boolean fields() {
        try {
            int a = Integer.parseInt(min.getValue()), b = Integer.parseInt(max.getValue());
            int minutes = Integer.parseInt(duration.getValue());
            if (Math.min(a, b) < -64 || Math.max(a, b) > 320 || minutes < 0 || minutes > 1440) {
                error = label("invalid_height");
                return false;
            }
            draft.minY = Math.min(a, b);
            draft.maxY = Math.max(a, b);
            draft.durationMinutes = minutes;
            error = Component.empty();
            return true;
        } catch (NumberFormatException ignored) {
            error = Component.translatable("screen.orepilot.invalid_number");
            return false;
        }
    }

    private boolean save() {
        if (source != CONTROL.currentProfile() || !fields()) return false;
        source.harvestMode = draft.harvestMode;
        source.minY = draft.minY;
        source.maxY = draft.maxY;
        source.stopWhenTargetsExhausted = draft.stopWhenTargetsExhausted;
        source.durationMinutes = draft.durationMinutes;
        source.oreTargets = new java.util.ArrayList<>(draft.oreTargets);
        source.oreBlacklist = new java.util.ArrayList<>(draft.oreBlacklist);
        MiningProfileStore.save();
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        g.fill(x - 5, y - 5, x + w + 5, y + 228, 0xEF101922);
        g.drawCenteredString(
                font,
                font.plainSubstrByWidth(title.getString() + " · " + source.dimension, w),
                width / 2,
                y + 1,
                0xFF69E3C1);
        g.drawString(font, label("min_y"), x, y + 45, 0xFFDBE6EC);
        g.drawString(font, label("max_y"), x + 91, y + 45, 0xFFDBE6EC);
        g.drawString(font, label("timer"), x + 183, y + 45, 0xFFDBE6EC);
        g.drawString(
                font,
                Component.translatable(
                        KEY + "page",
                        page + 1,
                        Math.max(1, (values().size() + 3) / 4),
                        values().size()),
                x,
                y + 177,
                0xFFA4B5CA);
        g.drawString(font, font.plainSubstrByWidth(error.getString(), w), x, y + 190, 0xFFFF977A);
        super.render(g, mx, my, partial);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }
}

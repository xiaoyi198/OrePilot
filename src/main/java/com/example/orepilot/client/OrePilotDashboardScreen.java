package com.example.orepilot.client;

import static com.example.orepilot.client.DeskButton.Tone.*;

import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

final class OrePilotDashboardScreen extends DeskScreen {
    private static final AutomationController CONTROL = AutomationController.INSTANCE;
    private static final String KEY = "screen.orepilot.dashboard.";
    private DeskButton toggle, timer, setup;
    private boolean busy;
    private int tab;

    OrePilotDashboardScreen(Screen parent) {
        super(parent, t("title"));
    }

    private static Component t(String key, Object... values) {
        return Component.translatable(KEY + key, values);
    }

    private DeskButton cell(String key, int row, int col, int columns, Runnable action) {
        int start = col * (w + 3) / columns;
        int end = (col + 1) * (w + 3) / columns - 3;
        return button(t(key), start, row, end - start, action);
    }

    @Override
    protected void init() {
        super.init();
        busy = CONTROL.running();
        String[] nav = {"jobs", "base", "mine", "depot"};
        for (int i = 0; i < nav.length; i++) {
            int active = i;
            if (i == 3) cell(nav[i], 20, i, 4, () -> DepotScreen.open(this, false)).active = !busy;
            else
                cell(
                                nav[i],
                                20,
                                i,
                                4,
                                () -> {
                                    tab = active;
                                    rebuildWidgets();
                                })
                        .tone(i == tab ? SELECTED : TAB);
        }
        setup = null;
        timer = null;
        toggle = null;
        switch (tab) {
            case 0 -> {
                toggle =
                        cell(
                                        "start",
                                        110,
                                        0,
                                        3,
                                        () -> {
                                            CONTROL.toggle();
                                            update();
                                        })
                                .tone(PRIMARY);
                cell(
                                "stop",
                                110,
                                1,
                                3,
                                () -> {
                                    CONTROL.stop();
                                    rebuildWidgets();
                                })
                        .tone(ALERT);
                cell("home_now", 110, 2, 3, CONTROL::home);
                cell("demand", 138, 0, 4, () -> minecraft.setScreen(new DemandScreen(this)))
                                .active =
                        !busy;
                cell("field", 138, 1, 4, () -> minecraft.setScreen(new FieldScreen(this))).active =
                        !busy;
                cell("queue", 138, 2, 4, () -> minecraft.setScreen(new QueueScreen(this))).active =
                        !busy;
                cell("reports", 138, 3, 4, () -> minecraft.setScreen(new ReportScreen(this)))
                                .active =
                        !busy;
                setup =
                        cell(
                                "set_home",
                                162,
                                0,
                                4,
                                () -> {
                                    CONTROL.setHome();
                                    update();
                                });
                setup.active = !busy;
                cell("deposit", 162, 1, 4, CONTROL::deposit);
                cell("stock", 162, 2, 4, CONTROL::stock).active = !busy;
                timer = cell("timer", 162, 3, 4, this::cycleTimer);
                timer.active = !busy;
                cell("check", 201, 0, 3, CONTROL::check).active = !busy;
                cell("config", 201, 1, 3, () -> minecraft.setScreen(new OrePilotConfigScreen(this)))
                                .active =
                        !busy;
                cell("close", 201, 2, 3, this::onClose);
            }
            case 1 -> {
                setup = cell("set_home", 123, 0, 2, CONTROL::setHome);
                setup.active = !busy;
                cell("detect", 123, 1, 2, CONTROL::autoDetectStations).active = !busy;
                cell("set_chest", 147, 0, 4, CONTROL::setChest).active = !busy;
                cell("set_crafting", 147, 1, 4, CONTROL::setCrafting).active = !busy;
                cell("set_supply", 147, 2, 4, CONTROL::setSupply).active = !busy;
                var furnace = cell("set_furnace", 147, 3, 4, CONTROL::setFurnace);
                furnace.setTooltip(Tooltip.create(t("furnace_tip")));
                furnace.active = !busy;
                cell(
                                        "supplies",
                                        171,
                                        0,
                                        3,
                                        () -> minecraft.setScreen(new OrePilotSupplyScreen(this)))
                                .active =
                        !busy;
                cell("clear_supply", 171, 1, 3, CONTROL::clearSupply).active = !busy;
                cell("clear_furnace", 171, 2, 3, CONTROL::clearFurnace).active = !busy;
                cell("config", 201, 0, 2, () -> minecraft.setScreen(new OrePilotConfigScreen(this)))
                                .active =
                        !busy;
                cell("close", 201, 1, 2, this::onClose);
            }
            case 2 -> {
                var choices = new String[] {"all", "iron", "diamond", "logs", "look"};
                for (int i = 0; i < choices.length; i++) {
                    String id = choices[i];
                    var preset =
                            cell("preset_" + id, 114, i, choices.length, () -> CONTROL.preset(id));
                    preset.setTooltip(Tooltip.create(t("preset_hint")));
                    preset.active = !busy;
                }
                cell(
                                        "profiles",
                                        140,
                                        0,
                                        2,
                                        () ->
                                                minecraft.setScreen(
                                                        new OrePilotMiningProfileScreen(this)))
                                .active =
                        !busy;
                cell(
                                        "supplies",
                                        140,
                                        1,
                                        2,
                                        () -> minecraft.setScreen(new OrePilotSupplyScreen(this)))
                                .active =
                        !busy;
                cell("add_target", 164, 0, 2, CONTROL::addOreFromCrosshair).active = !busy;
                cell("exclude", 164, 1, 2, CONTROL::addBlacklistFromCrosshair).active = !busy;
                toggle = cell("start", 201, 0, 3, CONTROL::toggle).tone(PRIMARY);
                cell("check", 201, 1, 3, CONTROL::check).active = !busy;
                cell("close", 201, 2, 3, this::onClose);
            }
        }
        if (setup != null) setup.setTooltip(Tooltip.create(t("base_tip")));
        update();
    }

    private void cycleTimer() {
        int n = CONTROL.currentProfile().durationMinutes;
        CONTROL.setDuration(n == 0 ? 15 : n < 30 ? 30 : n < 60 ? 60 : n < 120 ? 120 : 0);
        update();
    }

    private void update() {
        if (minecraft.player == null) return;
        var profile = CONTROL.currentProfile();
        if (timer != null)
            timer.setMessage(
                    profile.durationMinutes == 0
                            ? t("timer")
                            : t("minutes", profile.durationMinutes));
        if (setup != null) setup.tone(profile.homePosition.isBlank() ? PRIMARY : STANDARD);
        if (toggle != null) {
            toggle.setMessage(
                    t(CONTROL.running() ? "pause" : CONTROL.canResume() ? "resume" : "start"));
            toggle.active = !profile.homePosition.isBlank() || CONTROL.running();
        }
    }

    @Override
    public void tick() {
        if (busy != CONTROL.running()) rebuildWidgets();
        else update();
    }

    private void meter(
            GuiGraphics g,
            int col,
            ItemStack icon,
            double value,
            String label,
            int tint,
            int mx,
            int my) {
        int start = col * (w + 4) / 3;
        int span = (col + 1) * (w + 4) / 3 - start - 4;
        g.fill(x + start, y + 46, x + start + span, y + 72, 0xff1a3244);
        g.renderItem(icon, x + start + 4, y + 49);
        line(g, start + 24, 53, span - 26, label, LIGHT, mx, my);
        g.fill(x + start, y + 70, x + start + span, y + 72, 0xff314858);
        int bar = (int) Math.round(span * Math.max(0, Math.min(1, value)));
        g.fill(x + start, y + 70, x + start + bar, y + 72, tint);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        var p = minecraft.player;
        if (p == null) return;
        frame(g, CONTROL.stateText().getString());
        var profile = CONTROL.currentProfile();
        int tint = CONTROL.getLastError().isBlank() ? ACCENT : WARN;
        String message = CONTROL.getActivityMessage();
        if (profile.homePosition.isBlank()) {
            message = t("first").getString();
            tint = WARN;
        }
        if (tab == 0) {
            double usage = InventoryManager.occupiedRatio(p);
            int durability = InventoryManager.highestPickaxeDurabilityPercent(p);
            meter(
                    g,
                    0,
                    new ItemStack(Items.COOKED_BEEF),
                    p.getFoodData().getFoodLevel() / 20.0,
                    t("food", InventoryManager.countFood(p)).getString(),
                    p.getFoodData().getFoodLevel() <= 9 ? WARN : 0xfff0bb73,
                    mx,
                    my);
            meter(
                    g,
                    1,
                    new ItemStack(Items.IRON_PICKAXE),
                    durability / 100.0,
                    t("tool", durability < 0 ? "—" : durability + "%").getString(),
                    durability < 20 ? WARN : ACCENT,
                    mx,
                    my);
            meter(
                    g,
                    2,
                    new ItemStack(Items.CHEST),
                    usage,
                    t("bag", Math.round(usage * 100)).getString(),
                    usage >= OrePilotConfig.INVENTORY_FULL_THRESHOLD.get() ? WARN : 0xff86c6fe,
                    mx,
                    my);
            line(
                    g,
                    1,
                    78,
                    w - 2,
                    profile.name + "   /   " + CONTROL.stats().getString(),
                    DIM,
                    mx,
                    my);
            line(g, 1, 93, w - 2, message, tint, mx, my);
            g.fill(x, y + 192, x + w, y + 193, 0xff304b5e);
        } else if (tab == 1) {
            var data =
                    new String[] {
                        profile.homePosition,
                        profile.chestPosition,
                        profile.craftingPosition,
                        profile.supplyPosition,
                        profile.furnacePosition
                    };
            String[] names = {"home", "chest", "crafting", "supply", "furnace"};
            for (int i = 0; i < data.length; i++) {
                int left = i % 2 * (w / 2 + 2);
                String pos =
                        PositionCodec.decode(data[i])
                                .map(v -> v.blockPos().toShortString())
                                .orElse("—");
                line(
                        g,
                        left + 2,
                        51 + i / 2 * 17,
                        w / 2 - 6,
                        t(names[i], pos).getString(),
                        data[i].isBlank() ? DIM : LIGHT,
                        mx,
                        my);
            }
            line(g, 2, 102, w - 4, t("base_tip").getString(), DIM, mx, my);
        } else {
            line(
                    g,
                    2,
                    51,
                    w - 4,
                    t("profile", profile.name, profile.minY, profile.maxY).getString(),
                    ACCENT,
                    mx,
                    my);
            line(g, 2, 66, w - 4, String.join(", ", profile.oreTargets), LIGHT, mx, my);
            line(
                    g,
                    2,
                    81,
                    w - 4,
                    t("avoid", String.join(", ", profile.oreBlacklist)).getString(),
                    DIM,
                    mx,
                    my);
            line(g, 2, 97, w - 4, message, tint, mx, my);
        }
        super.render(g, mx, my, partial);
    }
}

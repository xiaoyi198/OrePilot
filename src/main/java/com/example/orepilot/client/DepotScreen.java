package com.example.orepilot.client;

import static com.example.orepilot.client.DeskButton.Tone.*;
import static com.example.orepilot.client.OreSurvey.pos;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.*;

final class DepotScreen extends DeskScreen {
    static final AutomationController CONTROL = AutomationController.INSTANCE;

    static Component t(String key, Object... args) {
        return Component.translatable("screen.orepilot.depot." + key, args);
    }

    static void rules() {
        if (CONTROL.running()) {
            ProfileActions.notifyPlayer(Component.translatable("message.orepilot.already_running"));
            return;
        }
        try {
            var book = DepotBook.bind(CONTROL.currentProfile());
            Minecraft.getInstance().setScreen(new DepotRulesScreen(null, book, ""));
        } catch (TaskFailure failure) {
            ProfileActions.notifyPlayer(failure.reason);
        }
    }

    static void open(Screen parent, boolean stock) {
        if (CONTROL.running()) {
            ProfileActions.notifyPlayer(Component.translatable("message.orepilot.already_running"));
            return;
        }
        try {
            var mc = Minecraft.getInstance();
            var book = DepotBook.bind(CONTROL.currentProfile());
            mc.setScreen(
                    stock ? new DepotItemsScreen(parent, book) : new DepotScreen(parent, book));
        } catch (TaskFailure failure) {
            ProfileActions.notifyPlayer(failure.reason);
        }
    }

    private final DepotBook book;
    private int bays = 4, lanes = 1;
    private int left;
    private DepotPreview preview;
    private Component message = Component.empty();
    private String status;
    private boolean changed;

    private DepotScreen(Screen parent, DepotBook book) {
        super(parent, t("title"));
        this.book = book;
        var layout = book.depot().layout;
        if (layout != null) {
            bays = layout.bays();
            lanes = layout.lanes();
        }
    }

    private DeskButton row(String label, int y, int i, int n, Runnable action) {
        int l = i * (w + 3) / n;
        return button(t(label), l, y, (i + 1) * (w + 3) / n - 3 - l, action);
    }

    private boolean run(String command) {
        var error = DepotActions.execute(command);
        if (error != null) {
            message = error;
            return false;
        }
        message = Component.empty();
        if (minecraft.screen == this) rebuildWidgets();
        return true;
    }

    private void setPlan(boolean build) {
        if (changed
                && !run((book.depot().layout == null ? "plan " : "resize ") + bays + " " + lanes))
            return;
        if (build) run("build");
    }

    @Override
    protected void init() {
        super.init();
        var d = book.depot();
        var prev = d.layout;
        var layout =
                prev == null
                        ? DepotActions.preview(minecraft, bays, lanes)
                        : new DepotLayout(prev.entrance(), prev.dx(), prev.dz(), bays, lanes);
        preview = new DepotPreview(minecraft, book, layout);
        changed = !layout.equals(prev);
        String stock = CONTROL.currentProfile().supplyPosition;
        status =
                DepotActions.status(book, book.bins(RunPlan.location(minecraft, stock)))
                        .getString();
        left = Math.min(153, w * 39 / 100);
        int half = (w - left - 4) / 2;
        button(
                t("depth", bays),
                left,
                21,
                half,
                () -> {
                    bays = bays % DepotLayout.MAX_BAYS + 1;
                    rebuildWidgets();
                });
        button(
                t("sides", lanes),
                left + half + 4,
                21,
                w - left - half - 4,
                () -> {
                    lanes = (lanes + 1) % (DepotLayout.MAX_LANES + 1);
                    rebuildWidgets();
                });
        var save =
                button(t(prev == null ? "save" : "resize"), left, 100, half, () -> setPlan(false));
        save.active = changed;
        if (save.active) save.setTooltip(Tooltip.create(t("bound_tip")));
        var build =
                button(
                                t(
                                        d.pending != null
                                                ? "resume"
                                                : d.units.isEmpty() ? "build" : "expand"),
                                left + half + 4,
                                100,
                                w - left - half - 4,
                                () -> setPlan(true))
                        .tone(PRIMARY);
        build.active = preview.selected >= 0;
        int i = 0;
        for (String dir : List.of("left", "forward", "right")) {
            boolean forward = dir.equals("forward");
            var direction = DepotLayout.Expansion.valueOf(dir.toUpperCase(Locale.ROOT));
            boolean enabled = !changed && d.pending == null && !d.units.isEmpty();
            boolean full = enabled && d.availablePhases(direction).isEmpty();
            boolean widen =
                    full && (forward ? bays < DepotLayout.MAX_BAYS : lanes < DepotLayout.MAX_LANES);
            var b =
                    row(
                            widen ? "more_" + dir : dir,
                            148,
                            i++,
                            4,
                            () -> {
                                if (!widen) run("expand " + dir);
                                else {
                                    if (forward) bays++;
                                    else lanes++;
                                    message = t("confirm_bounds");
                                    rebuildWidgets();
                                }
                            });
            b.active = enabled && (!full || widen);
            if (widen) b.setTooltip(Tooltip.create(t("more_tip")));
        }
        row(
                        d.automatic ? "auto_on" : "auto_off",
                        148,
                        3,
                        4,
                        () -> run("auto " + (d.automatic ? "off" : "on")))
                .setTooltip(Tooltip.create(t("auto_tip")));
        row("register", 172, 0, 5, () -> run("register"))
                .setTooltip(Tooltip.create(t("register_tip")));
        row("scan", 172, 1, 5, () -> run("scan"));
        row("sort", 172, 2, 5, () -> run("sort"));
        row("rules", 172, 3, 5, () -> minecraft.setScreen(new DepotRulesScreen(this, book, "")));
        row("items", 172, 4, 5, () -> open(this, true)).tone(SELECTED);
        row("lock", 200, 0, 4, () -> run("lock")).tone(ALERT);
        row("unlock", 200, 1, 4, () -> run("unlock"));
        row("store", 200, 2, 4, CONTROL::deposit);
        row("back", 200, 3, 4, this::onClose);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        frame(g, status);
        var layout = preview.layout;
        tooltip = preview.draw(g, x, y + 19, left - 6, 101, mx, my);
        int span = w - left - 1;
        line(
                g,
                left,
                47,
                span,
                t("dimensions", layout.width(), layout.length(), layout.limit() * 324).getString(),
                LIGHT,
                mx,
                my);
        String label = preview.selected < 0 ? "—" : layout.label(preview.selected);
        line(
                g,
                left,
                60,
                span,
                t("entrance", pos(layout.entrance()).toShortString(), label).getString(),
                DIM,
                mx,
                my);
        line(
                g,
                left,
                73,
                span,
                preview.needs().getString(),
                preview.selected < 0 ? WARN : LIGHT,
                mx,
                my);
        int offset = left;
        String[] names = {"built", "next", "blocked", "station"};
        int[] colors = {
            DepotPreview.READY, DepotPreview.NEXT, DepotPreview.STOP, DepotPreview.UTILITY
        };
        for (int j = 0; j < 4; j++) {
            g.fill(x + offset, y + 87, x + offset + 6, y + 93, colors[j]);
            line(g, offset + 8, 85, span / 4 - 9, t(names[j]).getString(), DIM, mx, my);
            offset += span / 4;
        }
        var info = !message.getString().isBlank() ? message : preview.conflict;
        if (info == null && !CONTROL.getLastError().isBlank())
            info = Component.literal(CONTROL.getLastError());
        line(
                g,
                1,
                130,
                w - 2,
                info != null ? info.getString() : t(changed ? "hint" : "guide").getString(),
                info == null ? ACCENT : WARN,
                mx,
                my);
        super.render(g, mx, my, partial);
    }
}

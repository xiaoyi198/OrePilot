package com.example.orepilot.client;

import static com.example.orepilot.client.FieldSpec.Kind.*;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

final class FieldScreen extends DeskScreen {
    private static final AutomationController CONTROL = AutomationController.INSTANCE;
    private FieldSpec.Kind kind = TIMBER;
    private EditBox size, amount, item;
    private boolean replant = true;
    private Component error;

    private static Component t(String key, Object... values) {
        return Component.translatable("field.orepilot." + key, values);
    }

    FieldScreen(Screen parent) {
        super(parent, t("title"));
    }

    @Override
    protected void init() {
        super.init();
        int i = 0;
        for (var choice : new FieldSpec.Kind[] {TIMBER, FARM, BREED, HAUL, TUNNEL, ROAD, FILL}) {
            int cols = i < 4 ? 4 : 3, col = i < 4 ? i : i - 4;
            int left = col * (w + 3) / cols;
            button(
                                    FieldRunner.label(choice),
                                    left,
                                    i < 4 ? 19 : 42,
                                    (col + 1) * (w + 3) / cols - left - 3,
                                    () -> {
                                        kind = choice;
                                        size = amount = item = null;
                                        error = null;
                                        rebuildWidgets();
                                    })
                            .active =
                    choice != kind;
            i++;
        }
        size =
                input(
                        w / 2 - 44,
                        99,
                        42,
                        3,
                        size == null ? String.valueOf(FieldSetup.size(kind)) : size.getValue(),
                        t("size"));
        amount =
                input(
                        w - 60,
                        99,
                        58,
                        5,
                        amount == null
                                ? String.valueOf(FieldSetup.amount(kind))
                                : amount.getValue(),
                        t("quota"));
        size.setFilter(s -> s.matches("[0-9]*"));
        amount.setFilter(s -> s.matches("[0-9]*"));
        size.setEditable(kind != HAUL);
        amount.setEditable(!kind.construction());
        boolean use = kind.needsItem() || kind == BREED;
        item =
                input(
                        1,
                        124,
                        w - 78,
                        128,
                        item == null ? FieldSetup.material(kind) : item.getValue(),
                        t("id"));
        item.visible = use;
        button(t("held"), w - 73, 123, 73, () -> item.setValue(FieldSetup.held())).visible = use;
        button(
                                t(replant ? "plant_on" : "plant_off"),
                                0,
                                123,
                                w,
                                () -> {
                                    replant = !replant;
                                    rebuildWidgets();
                                })
                        .visible =
                kind == TIMBER || kind == FARM;
        button(t("run"), 0, 202, w / 3 - 2, this::start).active = !CONTROL.running();
        button(
                                QueueActions.t("add"),
                                w / 3 + 1,
                                202,
                                w / 3 - 2,
                                () -> {
                                    try {
                                        var job =
                                                QueuedJob.draft(
                                                        CONTROL.currentProfile(),
                                                        RunPlan.Mode.FIELD,
                                                        spec(),
                                                        java.util.Map.of(),
                                                        false,
                                                        null);
                                        minecraft.setScreen(new ScheduleScreen(this, job));
                                    } catch (TaskFailure e) {
                                        error = e.reason;
                                    } catch (IllegalArgumentException invalid) {
                                        error = t("invalid");
                                    }
                                })
                        .active =
                !CONTROL.running();
        button(
                Component.translatable("gui.back"),
                2 * w / 3 + 2,
                202,
                w - 2 * w / 3 - 2,
                this::onClose);
    }

    private FieldSpec spec() {
        return FieldSetup.make(
                kind,
                Integer.parseInt(size.getValue()),
                Integer.parseInt(amount.getValue()),
                item.getValue(),
                replant);
    }

    private void start() {
        try {
            CONTROL.field(spec());
            if (!CONTROL.running()) error = Component.literal(CONTROL.getLastError());
        } catch (TaskFailure e) {
            error = e.reason;
        } catch (IllegalArgumentException bad) {
            error = Component.translatable("error.orepilot.field_invalid");
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        frame(g, FieldRunner.label(kind).getString());
        String key = kind.name().toLowerCase(Locale.ROOT);
        var desc = t("help_" + key);
        g.drawWordWrap(font, desc, x + 2, y + 66, w - 4, DIM);
        g.drawString(
                font,
                t(
                        kind == HAUL
                                ? "one"
                                : kind.area() ? "radius" : kind == FILL ? "side" : "length",
                        kind.maxSize()),
                x,
                y + 104,
                DIM,
                false);
        g.drawString(
                font,
                t(kind.construction() ? "ignored" : kind == BREED ? "pairs" : "quota"),
                x + w / 2 + 5,
                y + 104,
                DIM,
                false);
        if (kind == TUNNEL) line(g, 1, 129, w - 2, t("tunnel_tip").getString(), WARN, mx, my);
        try {
            var spec = spec();
            var start = OreSurvey.pos(spec.origin()).toShortString();
            String preview =
                    kind == HAUL
                            ? t(
                                            "route",
                                            OreSurvey.pos(spec.source()).toShortString(),
                                            OreSurvey.pos(spec.destination()).toShortString())
                                    .getString()
                            : kind.area()
                                    ? t("area", start, spec.size()).getString()
                                    : t(
                                                    "range",
                                                    OreSurvey.pos(spec.cell(0)).toShortString(),
                                                    OreSurvey.pos(spec.cell(spec.cells() - 1))
                                                            .toShortString(),
                                                    spec.cells())
                                            .getString();
            line(g, 0, 152, w, preview, ACCENT, mx, my);
        } catch (IllegalArgumentException | TaskFailure invalid) {
            line(
                    g,
                    0,
                    152,
                    w,
                    invalid instanceof TaskFailure e
                            ? e.reason.getString()
                            : t("invalid").getString(),
                    WARN,
                    mx,
                    my);
        }
        g.drawWordWrap(
                font,
                error == null ? t("safety") : error,
                x + 1,
                y + 170,
                w - 2,
                error == null ? DIM : WARN);
        super.render(g, mx, my, partial);
    }
}

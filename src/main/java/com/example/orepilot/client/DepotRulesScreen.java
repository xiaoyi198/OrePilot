package com.example.orepilot.client;

import static com.example.orepilot.client.DepotScreen.*;
import static com.example.orepilot.client.DeskButton.Tone.*;
import static com.example.orepilot.client.OreSurvey.pos;

import com.example.orepilot.client.DepotState.Bin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/** A shelf address stays pinned until the player explicitly restores automatic allocation. */
final class DepotRulesScreen extends DeskScreen {
    private static final int ROWS = 6;
    private final DepotBook book;
    private final String item;
    private List<Bin> bins = List.of(), shown = List.of();
    private List<String> tags = List.of();
    private int selected, offset, tag;
    private EditBox search, rule;
    private String message = "";
    private boolean error;

    DepotRulesScreen(Screen parent, DepotBook book, String item) {
        super(parent, t("rules"));
        this.book = book;
        this.item = item;
    }

    private static String label(String zone) {
        if (zone.isBlank()) return t("rule_free").getString();
        if (zone.startsWith("=")) return SourceGuide.label(zone.substring(1)) + " · " + zone;
        if (zone.startsWith("@")) return zone;
        String key = zone.replace("#forge:", "");
        return Component.translatableWithFallback("screen.orepilot.zone." + key, zone).getString()
                + (zone.startsWith("#") ? "  " + zone : "");
    }

    private void filter(String text) {
        String q = text.strip().toLowerCase(Locale.ROOT);
        shown =
                bins.stream()
                        .filter(
                                b ->
                                        b.code.toLowerCase(Locale.ROOT).contains(q)
                                                || b.zone.contains(q)
                                                || label(b.zone)
                                                        .toLowerCase(Locale.ROOT)
                                                        .contains(q)
                                                || b.stacks.stream()
                                                        .anyMatch(k -> k.id().contains(q)))
                        .toList();
        offset = selected = 0;
        message = "";
    }

    private void save(boolean auto) {
        if (shown.isEmpty()) return;
        var b = shown.get(selected);
        try {
            String value = auto ? "auto" : rule.getValue().trim();
            if (value.isBlank()) throw new IllegalArgumentException();
            DepotActions.setRule(book, b, value);
            message =
                    t("rule_saved", b.code, b.pinned ? b.zone : t("rule_auto").getString())
                            .getString();
            error = false;
        } catch (TaskFailure e) {
            message = e.reason.getString();
            error = true;
        } catch (IllegalArgumentException bad) {
            message = t("rule_hint").getString();
            error = true;
        }
    }

    @Override
    protected void init() {
        super.init();
        String id = item;
        if (id.isBlank() && !minecraft.player.getMainHandItem().isEmpty())
            id = RecipeCatalog.id(minecraft.player.getMainHandItem());
        String use = id;
        var entry =
                Targets.id(id)
                        .filter(ForgeRegistries.ITEMS::containsKey)
                        .map(ForgeRegistries.ITEMS::getValue);
        tags =
                entry.map(
                                i ->
                                        i.builtInRegistryHolder()
                                                .tags()
                                                .map(k -> "#" + k.location())
                                                .sorted(
                                                        Comparator.comparing(
                                                                        (String k) ->
                                                                                !k.startsWith(
                                                                                        "#forge:"))
                                                                .thenComparing(k -> k))
                                                .toList())
                        .orElse(List.of());
        var supply = RunPlan.location(minecraft, CONTROL.currentProfile().supplyPosition);
        bins =
                book.bins(supply).stream()
                        .filter(b -> !b.buffer)
                        .sorted(
                                Comparator.comparing((Bin b) -> b.quantity(use) == 0)
                                        .thenComparing(b -> b.code))
                        .toList();
        search =
                input(
                        1,
                        21,
                        w - 52,
                        128,
                        search == null ? "" : search.getValue(),
                        t("rule_search"));
        filter(search.getValue());
        search.setResponder(this::filter);
        button(Component.literal("▲"), w - 47, 20, 22, () -> scroll(-ROWS));
        button(Component.literal("▼"), w - 22, 20, 22, () -> scroll(ROWS));
        rule = input(1, 137, w - 2, 160, rule == null ? use : rule.getValue(), t("rule_hint"));
        int cell = (w + 4) / 4;
        button(t("rule_item"), 0, 161, cell - 4, () -> rule.setValue(use)).active =
                entry.isPresent();
        button(
                                t("rule_tag"),
                                cell,
                                161,
                                cell - 4,
                                () -> {
                                    if (!tags.isEmpty()) {
                                        rule.setValue(tags.get(tag % tags.size()));
                                        tag = (tag + 1) % tags.size();
                                    }
                                })
                        .active =
                !tags.isEmpty();
        button(t("rule_mod"), cell * 2, 161, cell - 4, () -> rule.setValue("@" + use.split(":")[0]))
                        .active =
                entry.isPresent();
        button(t("rule_auto"), cell * 3, 161, w - 3 * cell, () -> save(true)).tone(ALERT);
        button(t("rule_save"), 0, 202, (w - 4) / 2, () -> save(false)).tone(PRIMARY);
        button(t("back"), (w - 4) / 2 + 4, 202, w - (w - 4) / 2 - 4, this::onClose);
    }

    private void scroll(int n) {
        offset = Math.max(0, Math.min(Math.max(0, shown.size() - ROWS), offset + n));
        selected = Math.max(offset, Math.min(offset + ROWS - 1, selected));
        message = "";
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (mx >= x && mx <= x + w && my >= y + 43 && my < y + 134 && delta != 0) {
            scroll(delta > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && mx >= x && mx < x + w && my >= y + 43 && my < y + 43 + ROWS * 15) {
            int next = offset + (int) (my - y - 43) / 15;
            if (next < shown.size()) {
                selected = next;
                message = "";
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        frame(g, t("rule_total", shown.isEmpty() ? 0 : selected + 1, shown.size()).getString());
        if (shown.isEmpty()) line(g, 3, 77, w - 6, t("rule_empty").getString(), WARN, mx, my);
        for (int i = offset; i < Math.min(shown.size(), offset + ROWS); i++) {
            var b = shown.get(i);
            int top = 43 + 15 * (i - offset);
            g.fill(x, y + top, x + w, y + top + 14, i == selected ? 0xff20524f : 0xff1a3041);
            line(g, 4, top + 3, 60, b.code, LIGHT, mx, my);
            line(g, 66, top + 3, 42, b.used() + "/" + b.slots, DIM, mx, my);
            String zone = label(b.zone);
            line(
                    g,
                    110,
                    top + 3,
                    w - 116,
                    (b.pinned ? "◆ " : "") + zone + " · " + pos(b.at).toShortString(),
                    b.pinned ? ACCENT : LIGHT,
                    mx,
                    my);
        }
        line(
                g,
                1,
                187,
                w - 2,
                message.isEmpty() ? t("rule_tip").getString() : message,
                message.isEmpty() ? DIM : error ? WARN : ACCENT,
                mx,
                my);
        super.render(g, mx, my, partial);
    }
}

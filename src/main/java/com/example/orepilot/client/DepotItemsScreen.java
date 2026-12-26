package com.example.orepilot.client;

import static com.example.orepilot.client.DepotScreen.*;
import static com.example.orepilot.client.DeskButton.Tone.*;
import static com.example.orepilot.client.OreSurvey.pos;

import com.example.orepilot.client.DepotState.Bin;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.*;

/** Search is local. Get/locate verify the physical chest before they use it. */
final class DepotItemsScreen extends DeskScreen {
    private record Item(
            String id, String label, int count, int plain, String location, String codes) {}

    private final DepotBook book;
    private List<Item> all = List.of(), shown = List.of();
    private int selected, offset;
    private EditBox query, amount;
    private String notice = "";
    private static final int ROWS = 7;

    DepotItemsScreen(Screen parent, DepotBook book) {
        super(parent, t("items"));
        this.book = book;
    }

    private void refresh() {
        var bins = book.bins(RunPlan.location(minecraft, CONTROL.currentProfile().supplyPosition));
        var counts = new HashMap<String, Integer>();
        var plain = new HashMap<String, Integer>();
        var location = new HashMap<String, Bin>();
        var codes = new HashMap<String, Set<String>>();
        for (var bin : bins)
            for (var stack : bin.stacks) {
                codes.computeIfAbsent(stack.id(), x -> new LinkedHashSet<>()).add(bin.code);
                counts.merge(stack.id(), stack.count(), Integer::sum);
                if (stack.variant().isEmpty()) plain.merge(stack.id(), stack.count(), Integer::sum);
                location.merge(
                        stack.id(),
                        bin,
                        (a, b) -> a.quantity(stack.id()) >= b.quantity(stack.id()) ? a : b);
            }
        all =
                counts.entrySet().stream()
                        .sorted(
                                Map.Entry.<String, Integer>comparingByValue()
                                        .reversed()
                                        .thenComparing(Map.Entry.comparingByKey()))
                        .map(
                                e -> {
                                    var bin = location.get(e.getKey());
                                    return new Item(
                                            e.getKey(),
                                            SourceGuide.label(e.getKey()),
                                            e.getValue(),
                                            plain.getOrDefault(e.getKey(), 0),
                                            bin.code + " · " + pos(bin.at).toShortString(),
                                            String.join(", ", codes.get(e.getKey())));
                                })
                        .toList();
    }

    private void filter(String raw) {
        String s = raw.trim().toLowerCase(Locale.ROOT);
        shown =
                all.stream()
                        .filter(
                                i ->
                                        i.id().contains(s)
                                                || i.codes().toLowerCase(Locale.ROOT).contains(s)
                                                || i.label().toLowerCase(Locale.ROOT).contains(s))
                        .toList();
        offset = selected = 0;
        notice = "";
    }

    private void action(String op) {
        if (shown.isEmpty()) {
            notice = t("empty").getString();
            return;
        }
        var row = shown.get(selected);
        String n = op.equals("locate") ? "" : " " + amount.getValue().trim();
        if (!n.isEmpty() && !n.matches(" [0-9]{1,6}")) {
            notice = t("count").getString();
            return;
        }
        var error = DepotActions.execute(op + " " + row.id() + n);
        if (error != null) notice = error.getString();
        else if (op.equals("reserve"))
            notice =
                    t("saved", row.label(), book.depot().reserves.getOrDefault(row.id(), 0))
                            .getString();
    }

    @Override
    protected void init() {
        super.init();
        refresh();
        query = input(2, 21, w - 119, 100, query == null ? "" : query.getValue(), t("query"));
        filter(query.getValue());
        query.setResponder(this::filter);
        button(t("scan"), w - 110, 20, 53, () -> DepotActions.execute("scan"));
        button(t("sort"), w - 53, 20, 53, () -> DepotActions.execute("sort"));
        button(Component.literal("▲"), w - 20, 48, 20, () -> scroll(-ROWS));
        button(Component.literal("▼"), w - 20, 118, 20, () -> scroll(ROWS));
        int cell = (w + 4) / 5;
        button(t("locate"), 0, 175, cell - 4, () -> action("locate"));
        amount =
                input(
                        cell + 1,
                        176,
                        cell - 6,
                        6,
                        amount == null ? "1" : amount.getValue(),
                        t("count"));
        button(t("get"), 2 * cell, 175, cell - 4, () -> action("get")).tone(PRIMARY);
        button(t("put"), 3 * cell, 175, cell - 4, () -> action("put"))
                .setTooltip(net.minecraft.client.gui.components.Tooltip.create(t("put_tip")));
        button(t("reserve"), 4 * cell, 175, w - 4 * cell, () -> action("reserve"));
        button(
                t("rules"),
                w - 136,
                201,
                66,
                () ->
                        minecraft.setScreen(
                                new DepotRulesScreen(
                                        this,
                                        book,
                                        shown.isEmpty() ? "" : shown.get(selected).id())));
        button(t("back"), w - 66, 201, 66, this::onClose);
    }

    private void scroll(int by) {
        offset = Math.max(0, Math.min(Math.max(0, shown.size() - ROWS), offset + by));
        if (!shown.isEmpty()) selected = Math.max(offset, Math.min(offset + ROWS - 1, selected));
        notice = "";
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (mx >= x && mx < x + w && my >= y + 45 && my < y + 146 && delta != 0) {
            scroll(delta > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && mx >= x && mx < x + w - 24 && my >= y + 46 && my < y + 46 + ROWS * 14) {
            int index = offset + (int) (my - y - 46) / 14;
            if (index < shown.size()) {
                selected = index;
                notice = "";
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        frame(g, t("snapshot", shown.size()).getString());
        if (shown.isEmpty()) line(g, 3, 85, w - 35, t("empty").getString(), WARN, mx, my);
        for (int i = offset; i < Math.min(offset + ROWS, shown.size()); i++) {
            int top = 46 + 14 * (i - offset);
            var item = shown.get(i);
            g.fill(x, y + top, x + w - 24, y + top + 13, i == selected ? 0xff20524f : 0xff1a3041);
            int col = (w - 24) * 41 / 100;
            line(g, 4, top + 2, col - 7, item.label(), i == selected ? ACCENT : LIGHT, mx, my);
            line(g, col, top + 2, 47, "×" + item.count(), LIGHT, mx, my);
            line(g, col + 50, top + 2, w - col - 77, item.location(), DIM, mx, my);
        }
        if (!shown.isEmpty()) {
            var row = shown.get(selected);
            int held = book.depot().reserves.getOrDefault(row.id(), 0);
            line(g, 1, 149, w - 3, row.id() + " · " + row.codes(), DIM, mx, my);
            line(
                    g,
                    1,
                    161,
                    w - 3,
                    t("plain", Math.max(0, row.plain() - held), held, row.count() - row.plain())
                            .getString(),
                    ACCENT,
                    mx,
                    my);
        }
        line(
                g,
                1,
                206,
                w - 141,
                notice.isBlank() ? t("stock_tip").getString() : notice,
                notice.isBlank() ? DIM : WARN,
                mx,
                my);
        super.render(g, mx, my, partial);
    }
}

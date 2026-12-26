package com.example.orepilot.client;

import static com.example.orepilot.client.QueueActions.*;
import static com.example.orepilot.client.RunPlan.Mode;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class QueueScreen extends DeskScreen {
    private JobQueue saved = new JobQueue();
    private static final int ROWS = 5;
    private int index, offset;
    private Component error;
    private Button up, down, edit, remove, start, prev, next;

    QueueScreen(Screen parent) {
        super(parent, t("title"));
    }

    @Override
    protected void init() {
        super.init();
        try {
            saved = CONTROL.queue.read();
        } catch (TaskFailure failure) {
            error = failure.reason;
        }
        int col = (w + 3) / 5;
        int i = 0;
        for (var mode : new Mode[] {Mode.MINE, Mode.STOCK, Mode.DEPOSIT, Mode.DEPOT, Mode.HOME}) {
            var draft = draft(mode);
            button(
                                    Component.literal("+ ").append(label(draft)),
                                    col * i++,
                                    19,
                                    col - 3,
                                    () -> minecraft.setScreen(new ScheduleScreen(this, draft)))
                            .active =
                    !CONTROL.running();
        }
        prev = button(Component.literal("<"), 0, 147, 20, () -> select(index - ROWS));
        next = button(Component.literal(">"), 23, 147, 20, () -> select(index + ROWS));
        col = (w - 43) / 4;
        up = button(t("up"), 46, 147, col - 3, () -> move(-1));
        down = button(t("down"), 46 + col, 147, col - 3, () -> move(1));
        edit =
                button(
                        t("edit"),
                        46 + 2 * col,
                        147,
                        col - 3,
                        () ->
                                minecraft.setScreen(
                                        new ScheduleScreen(this, saved.at(index), saved, index)));
        remove =
                button(
                        t("remove"),
                        46 + 3 * col,
                        147,
                        col - 3,
                        () -> update(saved.remove(index), index));
        start =
                button(
                        t("start"),
                        0,
                        202,
                        w / 2 - 2,
                        () -> {
                            if (CONTROL.hasPausedQueue()) CONTROL.resume();
                            else CONTROL.startQueue();
                            if (!CONTROL.running())
                                error = Component.literal(CONTROL.getLastError());
                        });
        button(Component.translatable("gui.back"), w / 2 + 2, 202, w - w / 2 - 2, this::onClose);
        select(index);
    }

    private void select(int i) {
        index = Math.max(0, Math.min(saved.size() - 1, i));
        offset = index / ROWS * ROWS;
        boolean editable = !CONTROL.running() && saved.size() > 0;
        prev.active = offset > 0;
        next.active = offset + ROWS < saved.size();
        up.active = editable && index > 0;
        down.active = editable && index + 1 < saved.size();
        edit.active = remove.active = start.active = editable;
        start.setMessage(t(CONTROL.hasPausedQueue() ? "resume" : "start"));
    }

    private void move(int delta) {
        update(saved.move(index, index + delta), index + delta);
    }

    private void update(JobQueue value, int selected) {
        try {
            CONTROL.queue.edit(saved, value);
            saved = value;
            error = null;
            select(selected);
        } catch (TaskFailure failure) {
            error = failure.reason;
        }
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && mx >= x && mx < x + w && my >= y + 44 && my < y + 144) {
            select(offset + (int) ((my - y - 44) / 20));
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        select(index - (int) Math.signum(amount));
        return true;
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        frame(g, saved.size() + " / " + JobQueue.LIMIT);
        if (saved.size() == 0) g.drawWordWrap(font, t("empty"), x + 6, y + 62, w - 14, DIM);
        for (int i = offset; i < Math.min(offset + ROWS, saved.size()); i++) {
            var entry = saved.at(i);
            int top = 44 + 20 * (i - offset);
            String when =
                    entry.notBefore() > System.currentTimeMillis()
                            ? JobTiming.stamp(entry.notBefore())
                            : t("now").getString();
            String duration = entry.minutes() > 0 ? entry.minutes() + " min" : "—";
            g.fill(x, y + top, x + w, y + top + 18, i == index ? 0xff225065 : 0xff182f3f);
            if (i == index) g.fill(x, y + top, x + 2, y + top + 18, ACCENT);
            line(g, 6, top + 5, 22, (i + 1) + ".", DIM, mx, my);
            line(g, 27, top + 5, w - 193, label(entry).getString(), LIGHT, mx, my);
            line(g, w - 163, top + 5, 81, when, ACCENT, mx, my);
            line(g, w - 80, top + 5, 50, duration, DIM, mx, my);
            line(g, w - 28, top + 5, 27, "×" + entry.repeats(), LIGHT, mx, my);
            if (mx >= x && mx < x + w && my >= y + top && my < y + top + 18)
                tooltip = summary(entry);
        }
        g.drawWordWrap(
                font,
                error == null ? t("hint") : error,
                x + 1,
                y + 173,
                w - 2,
                error == null ? DIM : WARN);
        super.render(g, mx, my, partial);
    }
}

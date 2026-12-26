package com.example.orepilot.client;

import static com.example.orepilot.client.QueueActions.*;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.time.*;

final class ScheduleScreen extends DeskScreen {
    private final QueuedJob job;
    private final JobQueue original;
    private final int index;
    private EditBox due, budget, repeats, interval;
    private boolean audit;
    private Component error;
    private String originalDue;

    ScheduleScreen(Screen parent, QueuedJob job) {
        this(parent, job, null, -1);
    }

    ScheduleScreen(Screen parent, QueuedJob job, JobQueue original, int index) {
        super(parent, t("schedule"));
        this.job = job;
        this.original = original;
        this.index = index;
        audit = job.countStock();
        originalDue =
                job.notBefore() > System.currentTimeMillis()
                        ? JobTiming.display(job.notBefore())
                        : "";
    }

    @Override
    protected void init() {
        super.init();
        due = input(w / 2 - 77, 53, 70, 6, due == null ? originalDue : due.getValue(), t("now"));
        budget =
                input(
                        w - 68,
                        53,
                        66,
                        4,
                        budget == null ? "" + job.minutes() : budget.getValue(),
                        t("budget"));
        repeats =
                input(
                        w / 2 - 77,
                        80,
                        70,
                        2,
                        repeats == null ? "" + job.repeats() : repeats.getValue(),
                        t("repeat"));
        interval =
                input(
                        w - 68,
                        80,
                        66,
                        5,
                        interval == null ? "" + job.interval() : interval.getValue(),
                        t("interval"));
        boolean timed =
                job.mode() == RunPlan.Mode.MINE || job.goals().size() > 0 || job.field() != null;
        budget.setEditable(timed);
        boolean once =
                job.plot() != null || job.field() != null && job.field().kind().construction();
        interval.setEditable(!once);
        repeats.setEditable(!once);
        for (var box : new EditBox[] {budget, repeats, interval})
            box.setFilter(value -> value.matches("[0-9]*"));
        button(
                                t(audit ? "audit_on" : "audit_off"),
                                0,
                                107,
                                w,
                                () -> {
                                    audit = !audit;
                                    rebuildWidgets();
                                })
                        .visible =
                !job.goals().isEmpty();
        button(t(original == null ? "add" : "save"), 0, 202, w / 2 - 2, this::save).active =
                !CONTROL.running();
        button(Component.translatable("gui.cancel"), w / 2 + 1, 202, w - w / 2 - 1, this::onClose);
    }

    private QueuedJob value() {
        String text = due.getValue().strip();
        long start =
                text.isBlank()
                        ? 0
                        : text.equals(originalDue)
                                ? job.notBefore()
                                : JobTiming.next(text, ZonedDateTime.now()).toEpochMilli();
        return job.schedule(
                Integer.parseInt(budget.getValue()),
                start,
                Integer.parseInt(repeats.getValue()),
                Integer.parseInt(interval.getValue()),
                audit);
    }

    private void save() {
        try {
            QueuedJob entry = value();
            if (original == null) CONTROL.queue.append(entry);
            else CONTROL.queue.edit(original, original.replace(index, entry));
            ProfileActions.notifyPlayer(t("added", label(entry)));
            if (parent instanceof QueueScreen) onClose();
            else minecraft.setScreen(new QueueScreen(parent));
        } catch (IllegalArgumentException | DateTimeException invalid) {
            error = t("invalid");
        } catch (TaskFailure failure) {
            error = failure.reason;
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        frame(g, CONTROL.currentProfile().name);
        line(g, 1, 24, w - 2, summary(job), ACCENT, mx, my);
        String[] labels = {"due", "budget", "repeat", "interval"};
        for (int i = 0; i < 4; i++)
            line(
                    g,
                    i % 2 == 0 ? 1 : w / 2 + 5,
                    58 + i / 2 * 27,
                    w / 2 - 80,
                    t(labels[i]).getString(),
                    LIGHT,
                    mx,
                    my);
        if (job.goals().isEmpty())
            line(
                    g,
                    1,
                    113,
                    w - 2,
                    t(job.field() != null ? "frozen" : "active_profile").getString(),
                    DIM,
                    mx,
                    my);
        g.drawWordWrap(font, t("timing"), x + 1, y + 134, w - 2, DIM);
        try {
            var job = value();
            String text =
                    job.notBefore() == 0 ? t("now").getString() : JobTiming.stamp(job.notBefore());
            line(
                    g,
                    1,
                    183,
                    w - 2,
                    error == null
                            ? t("preview", text, job.repeats()).getString()
                            : error.getString(),
                    error == null ? ACCENT : WARN,
                    mx,
                    my);
        } catch (IllegalArgumentException | DateTimeException invalid) {
            line(g, 1, 183, w - 2, t("invalid").getString(), WARN, mx, my);
        }
        super.render(g, mx, my, partial);
    }
}

package com.example.orepilot.client;

import static com.example.orepilot.client.QueueActions.CONTROL;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;

final class ReportScreen extends DeskScreen {
    private ReportBook book = new ReportBook();
    private int index;
    private Component notice;
    private Button prev, next;

    ReportScreen(Screen parent) {
        super(parent, t("title"));
    }

    private static Component t(String key, Object... values) {
        return Component.translatable("report.orepilot." + key, values);
    }

    private static ReportBook load() {
        var p = CONTROL.currentProfile();
        return ReportBook.read(ReportBook.path(CONTROL.world(), p.dimension, p.name));
    }

    static Component export() {
        try {
            var book = load();
            if (book.jobs().isEmpty()) return t("empty");
            var path =
                    book.export(
                            net.minecraft.client.Minecraft.getInstance()
                                    .options
                                    .languageCode
                                    .startsWith("zh"));
            return t("saved", path.getFileName().toString());
        } catch (TaskFailure failure) {
            return failure.reason;
        }
    }

    @Override
    protected void init() {
        super.init();
        try {
            book = load();
        } catch (TaskFailure failure) {
            notice = failure.reason;
        }
        prev = button(Component.literal("<"), 0, 202, 26, () -> select(index - 1));
        next = button(Component.literal(">"), 80, 202, 26, () -> select(index + 1));
        button(t("export"), 112, 202, w - 182, () -> notice = export()).active =
                !book.jobs().isEmpty();
        button(Component.translatable("gui.back"), w - 66, 202, 66, this::onClose);
        select(index);
    }

    private void select(int i) {
        index = Math.max(0, Math.min(i, book.jobs().size() - 1));
        prev.active = index > 0;
        next.active = index + 1 < book.jobs().size();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double amount) {
        select(index - (int) Math.signum(amount));
        return true;
    }

    private static Component name(String task) {
        if (task.startsWith("DEPOT_")) return t(task.toLowerCase(Locale.ROOT));
        return switch (task) {
            case "WAIT", "ORDER", "AUDIT" -> t(task.toLowerCase(Locale.ROOT));
            case "MINE", "STOCK", "DEPOSIT", "HOME" ->
                    QueueActions.t(task.toLowerCase(Locale.ROOT));
            default -> Component.translatable("field.orepilot." + task.toLowerCase(Locale.ROOT));
        };
    }

    private String items(java.util.Map<String, Integer> values) {
        if (values.isEmpty()) return "—";
        var text = new java.util.StringJoiner("  ·  ");
        values.forEach((id, n) -> text.add(SourceGuide.label(id) + " × " + n));
        return text.toString();
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        frame(g, t("recent", book.jobs().size()).getString());
        if (book.jobs().isEmpty())
            g.drawWordWrap(font, notice == null ? t("empty") : notice, x + 4, y + 51, w - 10, DIM);
        else {
            var job = book.jobs().get(index);
            String result = t(job.status().toLowerCase(Locale.ROOT)).getString();
            int tint = job.status().equals("DONE") ? ACCENT : WARN;
            g.fill(x, y + 20, x + w, y + 44, 0xff1c3648);
            line(
                    g,
                    5,
                    28,
                    w - 10,
                    JobTiming.stamp(job.started())
                            + "   "
                            + name(job.task()).getString()
                            + "   ·   "
                            + result
                            + "   "
                            + job.duration(),
                    tint,
                    mx,
                    my);
            line(
                    g,
                    2,
                    52,
                    w - 4,
                    t(
                                    "work",
                                    job.actions(),
                                    job.stored(),
                                    job.trips(),
                                    job.supplies(),
                                    job.expansions())
                            .getString(),
                    LIGHT,
                    mx,
                    my);
            line(
                    g,
                    2,
                    70,
                    w - 4,
                    t("fight", job.swings(), job.shots(), job.guards(), job.retreats()).getString(),
                    LIGHT,
                    mx,
                    my);
            line(
                    g,
                    2,
                    87,
                    w - 4,
                    t("risk", job.health(), job.deaths(), job.replans()).getString(),
                    job.deaths() > 0 ? WARN : DIM,
                    mx,
                    my);
            g.fill(x, y + 102, x + w, y + 103, 0xff305067);
            line(g, 2, 110, w - 4, t("cargo", items(job.cargo())).getString(), ACCENT, mx, my);
            line(g, 2, 126, w - 4, t("crafted", items(job.crafted())).getString(), LIGHT, mx, my);
            line(
                    g,
                    2,
                    142,
                    w - 4,
                    t("restocked", items(job.restocked())).getString(),
                    LIGHT,
                    mx,
                    my);
            if (job.opened() > 0 || job.batches() > 0 || job.sortTrips() > 0)
                line(
                        g,
                        2,
                        157,
                        w - 4,
                        t(
                                        "depot_totals",
                                        job.opened(),
                                        job.batches(),
                                        job.sorted(),
                                        job.sortTrips(),
                                        job.peakSlots(),
                                        job.peakItems())
                                .getString(),
                        ACCENT,
                        mx,
                        my);
            if (!job.reason().isBlank()) line(g, 2, 170, w - 4, job.reason(), WARN, mx, my);
            line(
                    g,
                    2,
                    182,
                    w - 4,
                    notice == null ? t("legend").getString() : notice.getString(),
                    DIM,
                    mx,
                    my);
            g.drawCenteredString(
                    font, (index + 1) + "/" + book.jobs().size(), x + 53, y + 208, LIGHT);
        }
        super.render(g, mx, my, partial);
    }
}

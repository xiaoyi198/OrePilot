package com.example.orepilot.client;

import static com.example.orepilot.client.RunPlan.Mode;

import net.minecraft.network.chat.Component;

import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.Map;

final class QueueActions {
    static final AutomationController CONTROL = AutomationController.INSTANCE;

    static Component t(String key, Object... args) {
        return Component.translatable("queue.orepilot." + key, args);
    }

    static QueuedJob draft(Mode mode) {
        return QueuedJob.draft(CONTROL.currentProfile(), mode, null, Map.of(), false, null);
    }

    static Component label(QueuedJob entry) {
        if (entry.field() != null) return FieldRunner.label(entry.field().kind());
        if (entry.mode() == Mode.ORDER) return t("order", entry.goals().size());
        return t(entry.mode().name().toLowerCase(Locale.ROOT));
    }

    static String summary(QueuedJob entry) {
        String desc = label(entry).getString();
        if (entry.field() != null) {
            var spec = entry.field();
            desc +=
                    "   "
                            + OreSurvey.pos(spec.origin()).toShortString()
                            + "   "
                            + spec.size()
                            + " m";
            if (!spec.kind().construction()) desc += "   × " + spec.amount();
            if (!spec.item().isBlank()) desc += "   " + spec.item();
        }
        if (entry.mode() == Mode.ORDER) desc += "   " + entry.goals().toString();
        if (entry.mode() == Mode.MINE) desc += "   " + String.join(", ", entry.targets());
        return desc;
    }

    static void add(String text) {
        try {
            String[] args = text.strip().split("\\s+", 2);
            long due = 0;
            if (args[0].startsWith("+") || args[0].contains(":")) {
                if (args.length < 2) throw new IllegalArgumentException();
                due = JobTiming.next(args[0], ZonedDateTime.now()).toEpochMilli();
                args = args[1].split("\\s+", 2);
            }
            String extra = args.length == 1 ? "" : args[1];
            var profile = CONTROL.currentProfile();
            var entry =
                    switch (args[0]) {
                        case "sort" -> {
                            if (!extra.isBlank()) throw new IllegalArgumentException();
                            yield draft(Mode.DEPOT);
                        }
                        case "work" ->
                                QueuedJob.draft(
                                        profile,
                                        Mode.FIELD,
                                        FieldSetup.parse(extra),
                                        Map.of(),
                                        false,
                                        null);
                        case "list", "stored" ->
                                QueuedJob.draft(
                                        profile,
                                        Mode.ORDER,
                                        null,
                                        DemandInput.parse(extra, DemandInput.names()),
                                        args[0].equals("stored"),
                                        null);
                        case "mine", "stock", "deposit", "home" -> {
                            var base = draft(Mode.valueOf(args[0].toUpperCase(Locale.ROOT)));
                            if (extra.isBlank()) yield base;
                            if (base.mode() != Mode.MINE) throw new IllegalArgumentException();
                            yield base.schedule(Integer.parseInt(extra), 0, 1, 0, false);
                        }
                        default -> throw new IllegalArgumentException();
                    };
            CONTROL.queue.append(entry.schedule(entry.minutes(), due, 1, 0, entry.countStock()));
            ProfileActions.notifyPlayer(t("added", label(entry)));
        } catch (TaskFailure failure) {
            ProfileActions.notifyPlayer(failure.reason);
        } catch (DemandText.Invalid bad) {
            ProfileActions.notifyPlayer(
                    Component.translatable("demand.orepilot.invalid", bad.entry));
        } catch (IllegalArgumentException | java.time.DateTimeException bad) {
            ProfileActions.notifyPlayer(t("invalid"));
        }
    }

    static void remove(int index) {
        try {
            var saved = CONTROL.queue.read();
            if (index >= saved.size()) throw TaskFailure.pause("queue_changed");
            CONTROL.queue.edit(saved, saved.remove(index));
            ProfileActions.notifyPlayer(t("removed", label(saved.at(index))));
        } catch (TaskFailure failure) {
            ProfileActions.notifyPlayer(failure.reason);
        }
    }

    private QueueActions() {}
}

package com.example.orepilot.client;

import static com.example.orepilot.client.RunPlan.Mode;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.*;

/** Only an explicit Start arms this connection. A failed job stays at the front for inspection. */
final class QueueDirector {
    private final AutomationController control;
    private Path scope;
    private QueuedJob job;
    private Stocktake counted;
    private boolean armed;
    private boolean advancing;

    QueueDirector(AutomationController control) {
        this.control = control;
    }

    boolean armed() {
        return armed;
    }

    boolean advancing() {
        return advancing;
    }

    Path path() {
        var profile = control.currentProfile();
        if (control.world() == null) throw TaskFailure.pause("world");
        return WorldFiles.path("jobs", control.world(), profile.dimension, profile.name);
    }

    JobQueue read() {
        return JobQueue.read(path());
    }

    void edit(JobQueue expected, JobQueue next) {
        if (armed || control.running()) throw TaskFailure.pause("queue_active");
        Path current = path();
        if (!expected.equals(JobQueue.read(current))) throw TaskFailure.pause("queue_changed");
        next.save(current);
    }

    void append(QueuedJob draft) {
        var queue = read();
        if (queue.size() >= JobQueue.LIMIT) throw TaskFailure.pause("queue_full");
        if (!draft.matches(control.currentProfile())) throw TaskFailure.pause("profile_changed");
        edit(queue, queue.append(draft));
    }

    void discard() {
        armed = false;
        scope = null;
        counted = null;
        job = null;
    }

    void suspend() {
        armed = false;
    }

    void resume() {
        if (job == null) return;
        verify();
        armed = true;
    }

    private JobQueue verify() {
        if (!path().equals(scope) || !job.matches(control.currentProfile()))
            throw TaskFailure.pause("profile_changed");
        var saved = JobQueue.read(scope);
        if (saved.size() == 0 || !saved.at(0).equals(job)) throw TaskFailure.pause("queue_changed");
        return saved;
    }

    void start() {
        if (control.running() || armed) throw TaskFailure.pause("queue_active");
        if (control.hasPausedQueue()) throw TaskFailure.pause("queue_paused");
        discard();
        scope = path();
        var saved = JobQueue.read(scope);
        if (saved.size() == 0) throw TaskFailure.pause("queue_empty");
        job = saved.at(0);
        verify();
        armed = true;
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof DeskScreen || mc.screen instanceof OrePilotDashboardScreen)
            mc.setScreen(null);
        dispatch(mc);
    }

    boolean associated() {
        return job != null;
    }

    void dispatch(Minecraft mc) {
        if (!armed
                || control.hasSession()
                || mc.screen != null
                || mc.isPaused()
                || mc.getOverlay() != null) return;
        verify();
        Mode mode = job.stage(System.currentTimeMillis(), counted != null);
        MaterialOrder order = null;
        if (mode == Mode.ORDER) {
            try {
                var request =
                        DemandInput.parse(
                                job.goals().entrySet().stream()
                                        .map(e -> e.getKey() + " * " + e.getValue())
                                        .collect(java.util.stream.Collectors.joining(",")),
                                Map.of());
                var plan = DemandInput.calculate(mc, request, counted);
                DemandInput.warnMachines(plan);
                if (!plan.manual().isEmpty())
                    throw TaskFailure.pause(
                            "queue_manual", plan.manual().keySet().iterator().next());
                if (plan.gather().isEmpty()) {
                    ProfileActions.notifyPlayer(Component.translatable("message.orepilot.covered"));
                    finish(mode, null);
                    return;
                }
                order = DemandInput.prepare(mc, plan, counted, job.plot());
            } catch (MaterialPlanner.Limit limit) {
                throw new TaskFailure(Component.translatable("demand.orepilot.limit"));
            } catch (DemandText.Invalid bad) {
                throw new TaskFailure(Component.translatable("demand.orepilot.invalid", bad.entry));
            }
        }
        advancing = true;
        try {
            control.launchQueued(
                    mode, order, mode == Mode.FIELD ? new FieldTask(job.field()) : null);
        } finally {
            advancing = false;
        }
    }

    /** Re-evaluate material commitments before spending any warehouse stock on a new bay. */
    List<QueuedJob> commitments() {
        var pending = armed ? verify().finish(job, System.currentTimeMillis()) : read();
        var profile = control.currentProfile();
        return pending.entries().stream().filter(e -> e.matches(profile)).toList();
    }

    Set<String> futureSupplies() {
        if (!armed) return Set.of();
        var items = new HashSet<String>();
        for (var future : verify().finish(job, System.currentTimeMillis()).entries()) {
            var work = future.field();
            if (work != null && !work.item().isBlank() && work.kind() != FieldSpec.Kind.HAUL)
                items.add(work.item());
            if (!future.goals().isEmpty()
                    || work != null && work.kind() == FieldSpec.Kind.FARM && work.replant())
                items.addAll(
                        Set.of(
                                "minecraft:wheat_seeds",
                                "minecraft:beetroot_seeds",
                                "minecraft:nether_wart",
                                "minecraft:carrot",
                                "minecraft:potato",
                                "minecraft:cocoa_beans"));
            if (work != null && work.kind() == FieldSpec.Kind.TIMBER && work.replant())
                items.add("#minecraft:saplings");
            if (future.plot() != null) items.add("minecraft:bone_meal");
            if (!future.goals().isEmpty())
                items.addAll(
                        Set.of("minecraft:bucket", "minecraft:glass_bottle", "minecraft:bowl"));
        }
        return Set.copyOf(items);
    }

    RunPlan timing(RunPlan plan) {
        return armed ? plan.timing(job.minutes(), job.notBefore()) : plan;
    }

    void finish(Mode mode, Stocktake stock) {
        if (!armed || mode == Mode.WAIT) return;
        if (mode == Mode.AUDIT) {
            if (stock == null) throw TaskFailure.pause("queue_changed");
            counted = stock;
            return;
        }
        var saved = verify().finish(job, System.currentTimeMillis());
        saved.save(scope);
        counted = null;
        if (saved.size() == 0) {
            discard();
            ProfileActions.notifyPlayer(Component.translatable("queue.orepilot.finished"));
        } else job = saved.at(0);
    }
}

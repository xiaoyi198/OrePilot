package com.example.orepilot.client;

import static com.example.orepilot.client.RunPlan.Mode;

import com.example.orepilot.OrePilot;
import com.example.orepilot.config.MiningProfileStore;
import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** Lifecycle, preflight and user actions. Each start/resume gets a new exclusive session. */
public final class AutomationController extends ProfileActions {
    public static final AutomationController INSTANCE = new AutomationController();
    private final ServerConsent consent = new ServerConsent();
    final QueueDirector queue = new QueueDirector(this);
    private MiningSession session;
    private DemandScreen auditScreen;
    private DepotTask.Request depotRequest;
    private MiningSession.Bookmark paused;
    private AutomationState idle = AutomationState.IDLE;
    private String reason = "";
    private String lastCheck = "";
    private int mined, moved, elapsed;

    public AutomationState getState() {
        return session == null ? queue.armed() ? AutomationState.WAITING : idle : session.state();
    }

    boolean canResume() {
        return !running() && (paused != null || queue.associated());
    }

    boolean ownsMenu() {
        return session != null && session.ownsMenu();
    }

    boolean hasSession() {
        return session != null;
    }

    boolean hasPausedQueue() {
        return paused != null && queue.associated();
    }

    public boolean running() {
        return session != null || queue.armed();
    }

    public String getLastError() {
        return MiningProfileStore.failure().isEmpty()
                ? reason
                : Component.translatable("error.orepilot.profile_io", MiningProfileStore.failure())
                        .getString();
    }

    public String getActivityMessage() {
        if (!lastCheck.isEmpty() && !running()) return lastCheck;
        if (!getLastError().isEmpty()) return getLastError();
        if (session == null || session.detail().getString().isBlank())
            return stateText().getString();
        return session.detail().getString();
    }

    Component stateText() {
        return Component.translatable(
                "state.orepilot." + getState().name().toLowerCase(Locale.ROOT));
    }

    Component stats() {
        int seconds = (session == null ? elapsed : session.elapsed()) / 20;
        return Component.translatable(
                "hud.orepilot.stats",
                seconds / 60,
                seconds % 60,
                session == null ? mined : session.mined(),
                session == null ? moved : session.moved());
    }

    void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gameMode == null) {
            if (session != null || world() != null) onLogout();
            return;
        }
        consent.observe(mc);
        if (!running()) return;
        try {
            if (!consent.allowed(mc)) throw TaskFailure.pause("permission");
            if (session == null) {
                queue.dispatch(mc);
                return;
            }
            if (session.tick()) {
                var mode = session.mode();
                Stocktake audit = session.audit();
                var target = auditScreen;
                close(AutomationState.IDLE, null, true);
                if (idle == AutomationState.ERROR) {
                    queue.discard();
                    return;
                }
                if (queue.armed()) queue.finish(mode, audit);
                if (audit != null && target != null && mc.screen == null) {
                    target.accept(audit);
                    mc.setScreen(target);
                }
                if (mode != Mode.WAIT)
                    notifyPlayer(
                            Component.translatable("message.orepilot.task_complete")
                                    .append(" ")
                                    .append(stats()));
            }
        } catch (TaskFailure failure) {
            boolean urgent =
                    getState() == AutomationState.EVACUATING
                            || getState() == AutomationState.SURFACING
                            || getState() == AutomationState.RETREATING
                            || getState() == AutomationState.COMBAT;
            close(AutomationState.PAUSED, failure.reason);
            // In a private single-player world the normal pause menu buys time for
            // the player to take over. A server or an open LAN game cannot be frozen.
            if (urgent
                    && mc.screen == null
                    && mc.player != null
                    && mc.player.isAlive()
                    && !ServerConsent.multiplayer(mc)) mc.pauseGame(false);
        } catch (RuntimeException | LinkageError failure) {
            unexpected(failure);
        }
    }

    private void close(AutomationState next, Component cause) {
        close(next, cause, false);
    }

    private void close(AutomationState next, Component cause, boolean completed) {
        if (session != null) {
            var old = session;
            session = null;
            mined = old.mined();
            moved = old.moved();
            elapsed = old.elapsed();
            paused = next == AutomationState.IDLE ? null : old.bookmark();
            try {
                old.close();
            } catch (RuntimeException | LinkageError failure) {
                OrePilot.LOGGER.error("Could not release automation", failure);
                cause = Component.translatable("error.orepilot.cleanup");
                next = AutomationState.ERROR;
            }
            try {
                old.record(next, cause, completed);
            } catch (RuntimeException e) {
                OrePilot.LOGGER.warn("Failed to record run", e);
            }
        }
        if (next != AutomationState.IDLE) queue.suspend();
        if (next == AutomationState.IDLE) {
            paused = null;
            auditScreen = null;
        }
        lastCheck = "";
        idle = next;
        reason = cause == null ? "" : cause.getString();
        if (cause != null)
            notifyPlayer(Component.translatable("message.orepilot.paused_reason", cause));
    }

    private void unexpected(Throwable failure) {
        OrePilot.LOGGER.error("Automation stopped", failure);
        close(
                AutomationState.ERROR,
                Component.translatable(
                        "error.orepilot.unexpected", failure.getClass().getSimpleName()));
    }

    void onLogout() {
        queue.discard();
        close(AutomationState.IDLE, null);
        consent.reset();
        disconnectProfiles();
        elapsed = mined = moved = 0;
    }

    public void start() {
        launch(Mode.MINE, false);
    }

    public void stock() {
        launch(Mode.STOCK, false);
    }

    public void deposit() {
        if (session == null) launch(Mode.DEPOSIT, false);
        else {
            session.requestDeposit();
            var mc = Minecraft.getInstance();
            if (mc.screen instanceof OrePilotDashboardScreen) mc.setScreen(null);
        }
    }

    public void home() {
        queue.discard();
        if (session == null) launch(Mode.HOME, false);
        else {
            session.requestHome();
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof OrePilotDashboardScreen) mc.setScreen(null);
        }
    }

    public void toggle() {
        if (running()) pause();
        else if (canResume()) resume();
        else if (idle == AutomationState.ERROR || idle == AutomationState.PAUSED) {
            if (!reason.isBlank()) notifyPlayer(Component.literal(reason));
            var mc = Minecraft.getInstance();
            if (mc.screen == null) mc.setScreen(new OrePilotDashboardScreen(null));
            else if (mc.screen instanceof OrePilotDashboardScreen) start();
        } else start();
    }

    public void pause() {
        if (!running()) {
            notifyPlayer(Component.translatable("message.orepilot.not_running"));
            return;
        }
        close(AutomationState.PAUSED, null);
        notifyPlayer(stateText());
    }

    public void resume() {
        if (idle != AutomationState.PAUSED && idle != AutomationState.ERROR || running()) {
            notifyPlayer(Component.translatable("message.orepilot.not_paused"));
            return;
        }
        if (paused == null) {
            if (queue.associated()) {
                startQueue();
                return;
            }
            notifyPlayer(Component.translatable("message.orepilot.not_paused"));
            return;
        }
        launch(paused.mode(), true);
    }

    public void stop() {
        queue.discard();
        close(AutomationState.IDLE, null);
        notifyPlayer(
                Component.translatable("message.orepilot.stopped").append(" ").append(stats()));
    }

    private RunPlan validate(Minecraft mc, Mode mode, MaterialOrder order, FieldTask field) {
        if (mc.player == null || mc.level == null || mc.gameMode == null || !mc.player.isAlive())
            throw new TaskFailure(Component.translatable("message.orepilot.no_world"));
        currentProfile();
        if (!consent.allowed(mc)) {
            if (!consent.accepted()) consent.prompt(mc);
            throw TaskFailure.pause("permission");
        }
        if (!MiningProfileStore.failure().isBlank())
            throw TaskFailure.pause("profile_io", MiningProfileStore.failure());
        if (mc.player.containerMenu != mc.player.inventoryMenu
                || !mc.player.inventoryMenu.getCarried().isEmpty())
            throw TaskFailure.pause("menu_changed");
        var plan =
                RunPlan.from(
                        mc,
                        currentProfile(),
                        mode,
                        order,
                        field,
                        mode == Mode.DEPOT ? depotRequest : null);
        try {
            BaritoneBridge.check();
        } catch (LinkageError | RuntimeException failure) {
            OrePilot.LOGGER.warn("Baritone API unavailable", failure);
            throw TaskFailure.pause("baritone");
        }
        return plan;
    }

    public void check() {
        try {
            var plan = validate(Minecraft.getInstance(), Mode.MINE, null, null);
            Component ready =
                    Component.translatable("message.orepilot.ready", plan.targets().size());
            lastCheck = ready.getString();
            reason = "";
            notifyPlayer(ready);
        } catch (TaskFailure failure) {
            lastCheck = reason = failure.reason.getString();
            notifyPlayer(failure.reason);
        }
    }

    void audit(DemandScreen screen) {
        if (running()) return;
        auditScreen = screen;
        launch(Mode.AUDIT, false);
    }

    void gather(MaterialOrder order) {
        launch(Mode.ORDER, false, order, null);
    }

    private void launch(Mode mode, boolean resume) {
        launch(
                mode,
                resume,
                resume && paused != null ? paused.order() : null,
                resume && paused != null ? paused.field() : null);
    }

    void depot(DepotTask.Request request) {
        if (running()) throw TaskFailure.pause("queue_active");
        depotRequest = request;
        launch(Mode.DEPOT, false);
    }

    void field(FieldSpec spec) {
        launch(Mode.FIELD, false, null, new FieldTask(spec));
    }

    void startQueue() {
        if (running() || hasPausedQueue()) {
            notifyPlayer(
                    Component.translatable(
                            hasPausedQueue()
                                    ? "error.orepilot.queue_paused"
                                    : "error.orepilot.queue_active"));
            return;
        }
        try {
            queue.start();
        } catch (TaskFailure failure) {
            close(AutomationState.ERROR, failure.reason);
        } catch (RuntimeException | LinkageError failure) {
            unexpected(failure);
        }
    }

    void launchQueued(Mode mode, MaterialOrder order, FieldTask field) {
        if (mode == Mode.DEPOT)
            depotRequest =
                    new DepotTask.Request(DepotTask.Action.SORT, DepotLayout.Expansion.AUTO, "", 0);
        launch(mode, false, order, field);
    }

    private void launch(Mode mode, boolean resume, MaterialOrder order, FieldTask field) {
        if (running() && !queue.advancing()) {
            notifyPlayer(Component.translatable("message.orepilot.already_running"));
            return;
        }
        if (!resume) {
            if (!queue.advancing()) queue.discard();
            paused = null;
            if (mode != Mode.AUDIT) auditScreen = null;
        }
        Minecraft mc = Minecraft.getInstance();
        try {
            lastCheck = "";
            if (resume) queue.resume();
            RunPlan plan = queue.timing(validate(mc, mode, order, field));
            if (paused != null && !paused.matches(world(), plan)) {
                paused = null;
                throw TaskFailure.pause("profile_changed");
            }
            session = new MiningSession(mc, world(), plan, paused);
            reason = "";
            paused = null;
            idle = AutomationState.IDLE;
            if (mc.screen instanceof OrePilotDashboardScreen || mc.screen instanceof DeskScreen)
                mc.setScreen(null);
            notifyPlayer(Component.translatable("message.orepilot.started", plan.profile().name));
        } catch (TaskFailure failure) {
            close(AutomationState.ERROR, failure.reason);
        } catch (RuntimeException | LinkageError failure) {
            unexpected(failure);
        }
    }

    public void reloadConfig() {
        if (running()) pause();
        try {
            OrePilotConfig.reloadFromDisk();
            disconnectProfiles();
            notifyPlayer(Component.translatable("message.orepilot.config_reloaded"));
        } catch (OrePilotConfig.ConfigReloadException failure) {
            unexpected(failure);
        }
    }

    public void showStatus() {
        notifyPlayer(
                stateText()
                        .copy()
                        .append(" | ")
                        .append(stats())
                        .append(" | ")
                        .append(getActivityMessage()));
    }

    private AutomationController() {}
}

package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.pos;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.*;

final class DepotTask {
    enum Action {
        BUILD,
        SORT,
        SCAN,
        GET,
        PUT,
        LOCATE
    }

    static final class Request {
        final Action action;
        final DepotLayout.Expansion direction;
        final String id;
        final int quantity;
        int baseline = -1;

        Request(Action action, DepotLayout.Expansion direction, String id, int quantity) {
            this.action = action;
            this.direction = direction;
            this.id = id;
            this.quantity = quantity;
        }
    }

    private final Request request;
    private final DepotIO io;
    private final DepotBuild builder;
    private final Warehouse deposit;
    private final DepotIO.Survey survey;
    private DepotPull pull;
    private DepotSort sorter;
    private boolean scanned, balanced;
    Component detail = Component.empty();

    DepotTask(Minecraft mc, StationAccess station, RunPlan plan) {
        request = plan.request();
        io = new DepotIO(mc, station, plan);
        station.travel.strictTravel = true;
        if (io.depot.inTransit() && request.action != Action.SORT && request.action != Action.SCAN)
            throw TaskFailure.pause("depot_resume_sort");
        if (request.action != Action.BUILD && io.bins.isEmpty())
            throw TaskFailure.pause("no_warehouse");
        builder =
                request.action == Action.BUILD ? new DepotBuild(io, plan, request.direction) : null;
        deposit = request.action == Action.PUT ? new Warehouse(mc, station, plan, null) : null;
        if (request.action == Action.GET) {
            int have = RecipeCatalog.inventory(mc).getOrDefault(request.id, 0);
            if (request.baseline < 0) {
                request.baseline = have;
                io.depot.lastGet = new DepotReceipt(request.id, io.inventorySlots(request.id));
            }
            int need = Math.max(0, request.quantity + request.baseline - have);
            survey =
                    new DepotIO.Survey(
                            io,
                            request.id,
                            true,
                            need + io.depot.reserves.getOrDefault(request.id, 0));
        } else if (request.action == Action.LOCATE)
            survey = new DepotIO.Survey(io, request.id, false, 1);
        else survey = new DepotIO.Survey(io, true, request.action == Action.SORT);
    }

    int progress() {
        var log = io.access.log;
        return switch (request.action) {
            case BUILD -> builder.progress();
            case GET -> log.supplied.values().stream().mapToInt(n -> n).sum();
            case PUT -> log.cargo.values().stream().mapToInt(n -> n).sum();
            case SORT -> log.sorted;
            case SCAN, LOCATE -> log.opened;
        };
    }

    void release() {
        if (deposit != null) deposit.release();
        if (builder != null) builder.release();
    }

    boolean tick() {
        if (deposit != null) {
            boolean done = deposit.tick();
            detail = deposit.detail;
            return done;
        }
        if (builder != null) {
            boolean done = builder.tick();
            detail = builder.detail;
            return done;
        }
        if (!scanned) {
            if (request.action == Action.SORT && io.depot.inTransit()) {
                if (sorter == null) sorter = new DepotSort(io, false);
                detail = Component.translatable("activity.orepilot.depot_recovering");
                if (!sorter.drain()) return false;
                survey.first(io.active());
            }
            detail = Component.translatable("activity.orepilot.depot_check");
            if (!survey.tick(io)) return false;
            scanned = true;
        }
        if (request.action == Action.SORT) {
            if (!balanced) {
                if (sorter == null) sorter = new DepotSort(io, false);
                detail =
                        Component.translatable(
                                "activity.orepilot.depot_sort", io.access.log.sorted);
                if (!sorter.tick()) return false;
                balanced = true;
            }
            detail = Component.translatable("activity.orepilot.depot_arrange", io.disordered());
            if (!io.arrange()) return false;
        }
        if (request.action == Action.GET) {
            if (pull == null) {
                int n = request.baseline + request.quantity;
                int missing =
                        n
                                - RecipeCatalog.inventory(io.mc).getOrDefault(request.id, 0)
                                - io.observed.stream().mapToInt(b -> b.plain(request.id)).sum()
                                + io.depot.reserves.getOrDefault(request.id, 0);
                if (missing > 0)
                    throw TaskFailure.pause("depot_short", SourceGuide.label(request.id), missing);
                pull = new DepotPull(io, Map.of(request.id, n), true);
            }
            detail =
                    Component.translatable(
                            "activity.orepilot.depot_load", SourceGuide.label(request.id));
            return pull.tick();
        }
        if (request.action == Action.LOCATE) {
            var bin =
                    DepotIndex.search(io.observed, request.id).stream()
                            .findFirst()
                            .orElseThrow(
                                    () ->
                                            TaskFailure.pause(
                                                    "depot_short",
                                                    SourceGuide.label(request.id),
                                                    1));
            if (!io.access.travel.walk(io.mc.player, pos(bin.at), 3)) return false;
            Hands.aim(io.mc.player, net.minecraft.world.phys.Vec3.atCenterOf(pos(bin.at)));
            ProfileActions.notifyPlayer(
                    Component.literal(
                            bin.code
                                    + " · "
                                    + pos(bin.at).toShortString()
                                    + " × "
                                    + bin.quantity(request.id)));
            return true;
        }
        ProfileActions.notifyPlayer(DepotActions.status(io.book, io.bins));
        return true;
    }
}

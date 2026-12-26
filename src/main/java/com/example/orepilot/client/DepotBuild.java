package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.pos;

import com.example.orepilot.client.DepotLayout.*;
import com.example.orepilot.client.DepotState.Bin;
import com.example.orepilot.client.DepotState.Build;
import com.example.orepilot.config.MiningProfileStore;
import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;

import java.util.*;

/** A construction phase only becomes storage after every double chest has opened with 54 slots. */
final class DepotBuild {
    private final DepotIO io;
    private final Minecraft mc;
    private final DepotSite site;
    private final RunPlan plan;
    private final Expansion direction;
    private final DepotState depot;
    private final Set<String> protectedItems;
    private final DepotIO.Survey survey;
    private Phase phase;
    private Map<String, Integer> untouched = Map.of();
    private Build build;
    private DepotPlacer placer;
    private DepotPull pull;
    private Supplies supplies;
    private int verifying;
    private final List<Bin> tested = new ArrayList<>();
    private Bin next;
    private boolean stocked, arrived;
    Component detail = Component.empty();

    DepotBuild(DepotIO io, RunPlan plan, Expansion direction) {
        this.io = io;
        this.plan = plan;
        mc = io.mc;
        this.direction = direction;
        depot = io.depot;
        if (depot.layout == null) throw TaskFailure.pause("depot_plan");
        site = new DepotSite(mc, io.book, depot.layout);
        protectedItems = new HashSet<>(OrePilotConfig.PROTECTED_ITEMS.get());
        protectedItems.addAll(plan.profile().customSupplyItems);
        survey = new DepotIO.Survey(io, true, false);
    }

    int progress() {
        return build == null ? 0 : build.cursor + verifying;
    }

    void release() {
        if (placer != null) placer.release();
    }

    private Map<String, Integer> essentials(int cursor) {
        var needed = new LinkedHashMap<String, Integer>();
        for (int i = cursor; i < phase.parts().size(); i++) {
            String band = phase.parts().get(i).band();
            if (band.contains(":")) needed.merge(band, 1, Integer::sum);
        }
        return needed;
    }

    private void allocate() {
        var physical = io.stock();
        RecipeCatalog.inventory(mc).forEach((id, n) -> physical.merge(id, n, Integer::sum));
        var usable = DepotPalette.usable(physical, depot.reserves, protectedItems);
        Map<String, Integer> available;
        try {
            available =
                    DepotBudget.available(
                            usable,
                            plan.order(),
                            plan.field(),
                            AutomationController.INSTANCE.queue.commitments(),
                            stock -> new RecipeCatalog(mc, stock));
        } catch (MaterialPlanner.Limit limit) {
            throw TaskFailure.pause("depot_commitments");
        }
        int cursor = depot.pending == null ? 0 : depot.pending.cursor;
        var essentials = essentials(cursor);
        var bring = new LinkedHashMap<String, Integer>();
        if (!essentials.isEmpty()) {
            var estimate =
                    new MaterialPlanner(new RecipeCatalog(mc, available))
                            .plan(essentials, available);
            if (!estimate.gather().isEmpty()
                    || !estimate.manual().isEmpty()
                    || estimate.smelts() > 0
                    || !estimate.machines().isEmpty()) {
                var missing = new LinkedHashMap<>(estimate.gather());
                missing.putAll(estimate.manual());
                if (missing.isEmpty()) missing.putAll(essentials);
                var entry = missing.entrySet().iterator().next();
                throw TaskFailure.pause(
                        "depot_short", SourceGuide.label(entry.getKey()), entry.getValue());
            }
            estimate.used()
                    .forEach(
                            (id, n) -> {
                                bring.put(id, n);
                                available.merge(id, -n, Integer::sum);
                            });
        }
        available.entrySet().removeIf(e -> e.getValue() <= 0 || !site.material(e.getKey()));
        if (depot.pending == null) {
            var choice = DepotPalette.select(phase.costs(), available);
            if (!choice.complete()) throw TaskFailure.pause("depot_material", choice.shortfall());
            depot.pending = new Build(phase.index(), choice.bands());
            io.book.save();
        }
        build = depot.pending;
        var solids = phase.required(build.palette, build.cursor);
        for (var e : solids.entrySet()) {
            String id = e.getKey();
            if (essentials.containsKey(id)) continue;
            int missing = e.getValue() - available.getOrDefault(id, 0);
            if (missing > 0) throw TaskFailure.pause("depot_short", SourceGuide.label(id), missing);
            bring.merge(id, e.getValue(), Integer::sum);
        }
        untouched = DepotPalette.untouched(RecipeCatalog.inventory(mc), bring);
        pull = new DepotPull(io, bring, false);
        placer = new DepotPlacer(io, site, phase, build);
    }

    private boolean craft() {
        if (supplies != null) {
            detail = supplies.detail;
            if (!supplies.tick()) return true;
            supplies = null;
        }
        if (build.cursor >= phase.parts().size()) return false;
        var part = phase.parts().get(build.cursor);
        if (!part.band().contains(":")) return false;
        var item = DepotSite.item(part.band());
        int n =
                essentials(build.cursor).getOrDefault(part.band(), 0)
                        + untouched.getOrDefault(part.band(), 0);
        if (RecipeCatalog.inventory(mc).getOrDefault(part.band(), 0) >= n) return false;
        if (item == Items.CHEST && !OrePilotConfig.AUTO_CRAFT_CHEST.get())
            throw TaskFailure.pause("depot_short", item.getDescription(), n);
        var table = depot.bench == null ? plan.table() : pos(depot.bench);
        supplies = new Supplies(mc, io.access, plan.profile(), plan.home(), null, table, false);
        supplies.provisionOnly = true;
        var keep = new HashMap<>(untouched);
        for (int i = build.cursor; i < phase.parts().size(); i++) {
            var pending = phase.parts().get(i);
            if (!pending.band().contains(":"))
                keep.merge(pending.material(build.palette), 1, Integer::sum);
        }
        supplies.keep = keep;
        supplies.special =
                new Supplies.Need(
                        s -> s.is(item) && RecipeCatalog.basic(s),
                        item.getDescription(),
                        false,
                        true,
                        n);
        io.access.log.stocks++;
        return true;
    }

    boolean tick() {
        if (!arrived) {
            detail = Component.translatable("activity.orepilot.depot_check");
            if (!survey.tick(io)) return false;
            if (!io.access.travel.walk(mc.player, pos(depot.layout.entrance()), 2)) return false;
            arrived = true;
            phase = site.next(direction);
            if (depot.pending != null && depot.pending.placing) {
                var b = depot.pending;
                if (b.cursor < phase.parts().size() && site.matches(phase.parts().get(b.cursor), b))
                    b.cursor++;
                b.placing = false;
                io.book.save();
            }
            allocate();
        }
        if (!stocked) {
            detail =
                    Component.translatable(
                            "activity.orepilot.depot_load", depot.layout.label(phase.index()));
            if (!pull.tick()) return false;
            stocked = true;
            var obstruction = site.conflict(phase, build);
            if (obstruction.isPresent())
                throw TaskFailure.pause("depot_obstacle", pos(obstruction.get()).toShortString());
        }
        if (build.cursor < phase.parts().size()) {
            if (build.placing) {
                placer.tick();
                return false;
            }
            if (craft()) return false;
            var part = phase.parts().get(build.cursor);
            String id = part.material(build.palette);
            if (RecipeCatalog.inventory(mc).getOrDefault(id, 0) <= untouched.getOrDefault(id, 0))
                throw TaskFailure.pause("depot_short", SourceGuide.label(id), 1);
            if (part.kind() == Kind.BENCH) depot.bench = part.at();
            detail =
                    Component.translatable(
                            "activity.orepilot.depot_build",
                            depot.layout.label(build.index),
                            build.cursor + 1,
                            phase.parts().size(),
                            pos(part.at()).toShortString());
            placer.tick();
            return false;
        }
        if (verifying < phase.pairs().size()) {
            var pair = phase.pairs().get(verifying);
            detail = Component.translatable("activity.orepilot.depot_verify", pair.label());
            if (!pair.second().equals(io.book.mate(pair.first()))
                    || !pair.first().equals(io.book.mate(pair.second())))
                throw TaskFailure.pause("depot_changed", pos(pair.first()).toShortString());
            if (next == null)
                next = new Bin(pair.first(), pair.second(), pair.label(), pair.buffer());
            var menu = io.open(next);
            if (menu == null) return false;
            if (next.slots != 54)
                throw TaskFailure.pause("depot_changed", pos(pair.first()).toShortString());
            io.close();
            tested.add(next);
            next = null;
            verifying++;
            return false;
        }
        if (!io.access.travel.walk(mc.player, pos(depot.layout.at(phase.lane() * 4, 1, 2)), 1))
            return false;
        for (var part : phase.parts())
            if (!site.matches(part, build))
                throw TaskFailure.pause("depot_changed", pos(part.at()).toShortString());
        boolean changed = false;
        for (var bin : tested) {
            if (depot.find(bin.at) == null) depot.bins.add(bin);
            if (!io.bins.contains(bin)) io.bins.add(bin);
            if (bin.buffer && plan.profile().chestPosition.isBlank()) {
                plan.profile().chestPosition = PositionCodec.encode(mc.level, pos(bin.at));
                plan.profile().registeredChest = true;
                changed = true;
            }
        }
        for (var part : phase.parts()) {
            if (part.kind() == Kind.SUPPLY) {
                depot.supply = part.at();
                if (plan.profile().supplyPosition.isBlank()) {
                    plan.profile().supplyPosition = PositionCodec.encode(mc.level, pos(part.at()));
                    changed = true;
                }
            }
            if (part.kind() == Kind.BENCH && plan.profile().craftingPosition.isBlank()) {
                plan.profile().craftingPosition = PositionCodec.encode(mc.level, pos(part.at()));
                changed = true;
            }
        }
        depot.units.add(build);
        depot.pending = null;
        io.book.save();
        io.access.log.expansions += tested.size();
        if (changed) MiningProfileStore.save();
        ProfileActions.notifyPlayer(
                Component.translatable(
                        "message.orepilot.depot_ready",
                        depot.layout.label(build.index),
                        tested.size(),
                        tested.size() * 54));
        return true;
    }
}

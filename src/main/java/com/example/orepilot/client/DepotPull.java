package com.example.orepilot.client;

import com.example.orepilot.client.DepotState.Bin;

import net.minecraft.world.inventory.Slot;

import java.util.*;

/** Withdraw only verified plain stock, collecting all needed ingredients in each open menu. */
final class DepotPull {
    private final DepotIO io;
    private final Map<String, Integer> goals;
    private final Map<String, Integer> sent = new LinkedHashMap<>();
    private final boolean personal;
    private Bin current;
    int moved;

    DepotPull(DepotIO io, Map<String, Integer> goals, boolean personal) {
        this.personal = personal;
        this.io = io;
        this.goals = goals;
    }

    private Bin choose(Map<String, Integer> needs) {
        Bin best = null;
        long score = Long.MIN_VALUE;
        var here = OreSurvey.point(io.mc.player.blockPosition());
        for (var bin : io.observed) {
            if (!io.bins.contains(bin)) continue;
            long help = 0;
            for (var entry : needs.entrySet()) {
                int found = Math.min(bin.plain(entry.getKey()), entry.getValue());
                if (found > 0) help += 1000L * found / entry.getValue() + found;
            }
            if (help == 0) continue;
            if (io.active() == bin) return bin;
            long value = help * 10 - bin.at.distance(here);
            if (value > score) {
                score = value;
                best = bin;
            }
        }
        return best;
    }

    boolean tick() {
        if (io.moving()) {
            int n = io.confirm();
            if (n == 0) return false;
            if (n != sent.values().stream().mapToInt(Integer::intValue).sum())
                throw TaskFailure.pause("depot_exchange");
            moved += n;
            sent.forEach(io.access.log::supplied);
            sent.clear();
            current = null;
        }
        var inventory = RecipeCatalog.inventory(io.mc);
        var needs = new LinkedHashMap<String, Integer>();
        goals.forEach(
                (id, n) -> {
                    int missing = n - inventory.getOrDefault(id, 0);
                    if (missing > 0) needs.put(id, missing);
                });
        if (needs.isEmpty()) {
            io.close();
            io.book.save();
            return true;
        }
        if (current == null) {
            current = choose(needs);
            if (current == null) {
                var e = needs.entrySet().iterator().next();
                throw TaskFailure.pause("depot_short", SourceGuide.label(e.getKey()), e.getValue());
            }
        }
        var menu = io.open(current);
        if (menu == null) return false;
        for (var entry : needs.entrySet()) {
            String id = entry.getKey();
            int available =
                    io.observed.stream().mapToInt(b -> b.plain(id)).sum()
                            - io.depot.reserves.getOrDefault(id, 0);
            if (available < entry.getValue())
                throw TaskFailure.pause(
                        "depot_short",
                        SourceGuide.label(id),
                        entry.getValue() - Math.max(0, available));
        }
        for (Slot source : menu.slots) {
            if (!io.chest(source)
                    || !source.mayPickup(io.mc.player)
                    || !RecipeCatalog.basic(source.getItem())) continue;
            String id = RecipeCatalog.id(source.getItem());
            int n = needs.getOrDefault(id, 0);
            if (n <= 0) continue;
            var target =
                    personal
                            ? io.packTarget(
                                    menu,
                                    source.getItem(),
                                    Math.min(n, source.getItem().getCount()))
                            : io.findTarget(menu, source.getItem(), true);
            if (target == null) {
                if (io.moving()) break;
                throw TaskFailure.pause("no_room");
            }
            int amount = io.send(menu, source, target, n, !personal);
            sent.merge(id, amount, Integer::sum);
            needs.put(id, n - amount);
            if (!io.room()) break;
        }
        if (!io.moving()) {
            current = null;
            io.close();
        }
        return false;
    }
}

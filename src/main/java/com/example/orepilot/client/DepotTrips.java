package com.example.orepilot.client;

import com.example.orepilot.client.DepotBalance.Move;
import com.example.orepilot.client.DepotState.Bin;
import com.example.orepilot.client.DepotState.Stack;
import com.example.orepilot.client.TunnelPlanner.Point;

import java.util.*;

/**
 * Prefer finishing a destination over starting another. Collect shared sources on the same pass.
 */
final class DepotTrips {
    /** Best complete merge, then empty backpack/hotbar, then the largest partial transfer. */
    static int fit(int amount, int held, int max, boolean quick) {
        int room = max - held;
        if (room <= 0 || amount <= 0) return Integer.MAX_VALUE;
        if (room < amount) return Math.max(2, Integer.MAX_VALUE - room);
        if (held == 0) return quick ? 1 : 0;
        return -held;
    }

    private static final class Stop {
        final Bin bin;
        final Map<Stack, Integer> counts = new HashMap<>();
        final Set<Bin> sources = new LinkedHashSet<>();
        int slots;

        Stop(Bin bin) {
            this.bin = bin;
        }
    }

    static List<Bin> itinerary(Collection<List<Move>> routes, Point player, int availableSlots) {
        var pending = new LinkedHashMap<Bin, Stop>();
        for (var work : routes)
            for (var m : work) {
                var stop = pending.computeIfAbsent(m.to(), Stop::new);
                stop.sources.add(m.from());
                stop.counts.merge(m.stack().size(1), m.count(), Integer::sum);
            }
        for (var stop : pending.values())
            for (var e : stop.counts.entrySet())
                stop.slots += 1 + (e.getValue() - 1) / Math.max(1, e.getKey().max());
        int remaining = Math.max(1, availableSlots);
        var order = new ArrayList<Bin>();
        var pickups = new HashSet<Bin>();
        var last = player;
        while (!pending.isEmpty() && remaining > 0) {
            Stop best = null;
            long lowest = Long.MAX_VALUE;
            for (var stop : pending.values()) {
                int overlap = 0;
                int near = Integer.MAX_VALUE;
                for (var src : stop.sources) {
                    if (pickups.contains(src)) overlap++;
                    near = Math.min(near, player.distance(src.at));
                }
                long travel =
                        stop.bin.at.distance(last) + near + 6L * (stop.sources.size() - overlap);
                int useful = Math.min(remaining, stop.slots);
                long score =
                        (stop.slots > remaining ? 70 : 0)
                                + travel * 10 / (useful + 1)
                                - useful * 3L;
                if (score < lowest) {
                    lowest = score;
                    best = stop;
                }
            }
            order.add(best.bin);
            pickups.addAll(best.sources);
            remaining -= best.slots;
            last = best.bin.at;
            pending.remove(best.bin);
        }
        return order;
    }

    private DepotTrips() {}
}

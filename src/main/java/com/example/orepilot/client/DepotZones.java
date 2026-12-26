package com.example.orepilot.client;

import com.example.orepilot.client.DepotState.Bin;
import com.example.orepilot.client.DepotState.Stack;

import java.util.*;

/** Allocate shelf homes from actual stack equivalents. Pinned rules are never replaced. */
final class DepotZones {
    static boolean bulk(int quantity, int max) {
        return max > 1 && quantity >= Math.max(96, max * 6);
    }

    static void assign(List<Bin> bins) {
        var totals = new HashMap<String, Integer>();
        var stock = DepotBalance.unpinned(bins);
        for (var local : stock.values())
            local.forEach((key, n) -> totals.merge(key.id(), n, Integer::sum));
        var binsByClass = new TreeMap<String, Map<Stack, Integer>>();
        var held = new LinkedHashMap<Bin, Map<String, Integer>>();
        var addresses = new HashMap<Bin, String>();
        var candidates = new LinkedHashSet<Bin>();
        for (var b : bins) {
            if (b.locked) continue;
            var local = new HashMap<String, Integer>();
            if (!b.buffer && !b.pinned) {
                candidates.add(b);
                held.put(b, local);
                addresses.put(b, b.zone);
            }
            for (var entry : stock.get(b).entrySet()) {
                var k = entry.getKey().size(entry.getValue());
                String zone =
                        bulk(totals.getOrDefault(k.id(), 0), k.max()) ? "=" + k.id() : k.group();
                binsByClass
                        .computeIfAbsent(zone, z -> new LinkedHashMap<>())
                        .merge(k.size(1), k.count(), Integer::sum);
                local.merge(zone, 1 + (k.count() - 1) / Math.max(1, k.max()), Integer::sum);
            }
        }
        var demand = new TreeMap<String, Integer>();
        for (var e : binsByClass.entrySet()) {
            int slots = 0;
            for (var m : e.getValue().entrySet())
                slots += 1 + (m.getValue() - 1) / Math.max(1, m.getKey().max());
            demand.put(e.getKey(), slots);
        }
        if (candidates.isEmpty()) return;
        // Larger classes get first choice. A location already containing this class wins ties.
        var classes =
                demand.keySet().stream()
                        .sorted(
                                Comparator.<String>comparingInt(demand::get)
                                        .reversed()
                                        .thenComparing(Comparator.naturalOrder()))
                        .toList();
        for (var zone : classes) {
            int remaining = demand.get(zone);
            Bin anchor = null;
            while (remaining > 0 && !candidates.isEmpty()) {
                Bin chosen = null;
                long best = Long.MIN_VALUE;
                for (var b : candidates) {
                    int here = held.get(b).getOrDefault(zone, 0);
                    int other = Math.max(0, (int) b.used() - here);
                    int distance = anchor == null ? 0 : anchor.at.distance(b.at);
                    // Keep the main stack where it is. Empty shelves beat unrelated occupied
                    // shelves.
                    long score =
                            here * 500L
                                    + Math.min(remaining, b.slots) * 3L
                                    - other * 9L
                                    - distance * 2L;
                    if (zone.equals(addresses.get(b))) score += here == 0 ? 20 : 900;
                    if (here > 0 && here + b.free >= Math.min(remaining, b.slots)) score += 60;
                    if (score > best) {
                        best = score;
                        chosen = b;
                    }
                }
                if (chosen == null) break;
                candidates.remove(chosen);
                chosen.zone = zone;
                remaining -= Math.max(1, chosen.slots);
                if (anchor == null) anchor = chosen;
            }
        }
        // A spare shelf is available to any class. Occupied surplus is drained by the move planner.
        for (var spare : candidates) spare.zone = "";
    }

    private DepotZones() {}
}

package com.example.orepilot.client;

import java.util.*;

/**
 * A task is paid by items in the backpack and confirmed deposits, never by ore blocks that
 * disappeared. Partial runs can be resumed without counting the same stack twice.
 */
final class MaterialOrder {
    final MaterialPlanner.Result plan;
    TunnelPlanner.Point mossPlot, origin;
    final Map<String, Integer> supplies;
    FieldTask planting;
    String activeLocal;
    Conversion.Step conversion;
    final Map<String, Integer> delivered = new LinkedHashMap<>();
    final Map<String, Integer> required = new LinkedHashMap<>();
    final Map<String, Integer> reserved;

    MaterialOrder(MaterialPlanner.Result plan) {
        this.plan = plan;
        supplies = plan.supplies();
        reserved = new LinkedHashMap<>(plan.used());
        // Finish local farm and animal work before leaving for a distant vein.
        for (var e :
                plan.gather().entrySet().stream()
                        .sorted(
                                Comparator.comparing(
                                        v -> plan.sources().get(v.getKey()).method().digging()))
                        .toList())
            required.put(e.getKey(), e.getValue() + reserved.getOrDefault(e.getKey(), 0));
    }

    void deposit(String id, int count) {
        if (count > 0 && (reserved.containsKey(id) || required.containsKey(id)))
            delivered.merge(id, count, Integer::sum);
    }

    int missing(String id, Map<String, Integer> inventory) {
        return Math.max(
                0,
                required.getOrDefault(id, reserved.getOrDefault(id, 0))
                        - inventory.getOrDefault(id, 0)
                        - delivered.getOrDefault(id, 0));
    }

    String next(Map<String, Integer> inventory) {
        for (String key : required.keySet()) if (missing(key, inventory) > 0) return key;
        return null;
    }

    String lost(Map<String, Integer> inventory) {
        for (String key : reserved.keySet())
            if (!required.containsKey(key) && missing(key, inventory) > 0) return key;
        return null;
    }

    List<String> targets() {
        return plan.sources().values().stream()
                .filter(s -> s.method().digging())
                .flatMap(s -> s.blocks().stream())
                .distinct()
                .toList();
    }
}

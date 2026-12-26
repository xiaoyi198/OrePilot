package com.example.orepilot.client;

import java.util.*;

/**
 * Freeze a palette for one extension. Prefer whole strips, then use every safe remainder down to a
 * single block.
 */
final class DepotPalette {
    record Choice(Map<String, String> bands, int shortfall) {
        boolean complete() {
            return shortfall == 0;
        }
    }

    static Map<String, Integer> usable(
            Map<String, Integer> physical, Map<String, Integer> reserved, Set<String> locked) {
        var stock = new TreeMap<String, Integer>();
        physical.forEach(
                (id, n) -> {
                    int amount = n - Math.max(0, reserved.getOrDefault(id, 0));
                    if (!locked.contains(id) && amount > 0) stock.put(id, amount);
                });
        return stock;
    }

    /**
     * Preserve every original item over the planned input. Withdrawals only fill the difference.
     */
    static Map<String, Integer> untouched(
            Map<String, Integer> inventory, Map<String, Integer> need) {
        var result = new HashMap<String, Integer>();
        inventory.forEach(
                (id, n) -> {
                    int unallocated = n - need.getOrDefault(id, 0);
                    if (unallocated > 0) result.put(id, unallocated);
                });
        return Map.copyOf(result);
    }

    static Choice select(Map<String, Integer> costs, Map<String, Integer> stock) {
        var left = new TreeMap<>(stock);
        var bands = new LinkedHashMap<String, String>();
        var groups =
                costs.entrySet().stream()
                        .filter(e -> !e.getKey().contains(":"))
                        .sorted(Map.Entry.<String, Integer>comparingByValue().reversed())
                        .toList();
        int missing = 0;
        String family = "", material = null;
        for (var group : groups) {
            String f = group.getKey().split("/")[0];
            int count = group.getValue();
            if (!f.equals(family) || material == null || left.getOrDefault(material, 0) < count) {
                // Prefer a uniform run; change material only where a new complete panel can start.
                material =
                        left.entrySet().stream()
                                .filter(e -> e.getValue() >= count)
                                .min(
                                        Map.Entry.<String, Integer>comparingByValue()
                                                .reversed()
                                                .thenComparing(Map.Entry.comparingByKey()))
                                .map(Map.Entry::getKey)
                                .orElse(null);
                family = f;
            }
            if (material == null) {
                int slot = 0;
                while (slot < count) {
                    var best =
                            left.entrySet().stream()
                                    .filter(e -> e.getValue() > 0)
                                    .min(
                                            Map.Entry.<String, Integer>comparingByValue()
                                                    .reversed()
                                                    .thenComparing(Map.Entry.comparingByKey()))
                                    .orElse(null);
                    if (best == null) {
                        missing += count - slot;
                        break;
                    }
                    int n = Math.min(count - slot, best.getValue());
                    for (int j = 0; j < n; j++)
                        bands.put(group.getKey() + "~" + slot++, best.getKey());
                    left.merge(best.getKey(), -n, Integer::sum);
                }
                continue;
            }
            left.merge(material, -count, Integer::sum);
            bands.put(group.getKey(), material);
        }
        return new Choice(Collections.unmodifiableMap(bands), missing);
    }

    private DepotPalette() {}
}

package com.example.orepilot.client;

import java.util.*;

/** Accumulates one logical job, including its paused/resumed segments. */
final class RunLog {
    final UUID id = UUID.randomUUID();
    final long started = System.currentTimeMillis();
    int swings, shots, guards, retreats, deaths, replans, trips, stocks, expansions;
    int opened, batches, sortTrips, sorted, peakSlots, peakItems;

    private boolean inShipment;

    // A resumed session may reconstruct a sorter halfway through the same trip.
    void shipment(int slots, int items) {
        if (!inShipment) sortTrips++;
        inShipment = true;
        peakSlots = Math.max(peakSlots, slots);
        peakItems = Math.max(peakItems, items);
    }

    void shipmentDone() {
        inShipment = false;
    }

    float minimumHealth = Float.MAX_VALUE;
    final Map<String, Integer> cargo = new TreeMap<>();
    final Map<String, Integer> crafted = new TreeMap<>();
    final Map<String, Integer> supplied = new TreeMap<>();

    void stored(String item, int n) {
        if (item != null && n > 0) cargo.merge(item, n, Integer::sum);
    }

    void crafted(String item, int n) {
        if (item != null && n > 0) crafted.merge(item, n, Integer::sum);
    }

    void supplied(String item, int n) {
        if (item != null && n > 0) supplied.merge(item, n, Integer::sum);
    }

    void observe(float health) {
        if (Float.isFinite(health)) minimumHealth = Math.min(minimumHealth, Math.max(0, health));
    }

    RunReport snapshot(
            String task, String status, String reason, int elapsed, int units, int moved) {
        return new RunReport(
                id,
                started,
                System.currentTimeMillis(),
                task,
                status,
                reason,
                elapsed,
                units,
                moved,
                trips,
                stocks,
                expansions,
                swings,
                shots,
                guards,
                retreats,
                deaths,
                replans,
                minimumHealth == Float.MAX_VALUE ? 0 : minimumHealth,
                cargo,
                crafted,
                supplied,
                opened,
                batches,
                sortTrips,
                sorted,
                peakSlots,
                peakItems);
    }
}

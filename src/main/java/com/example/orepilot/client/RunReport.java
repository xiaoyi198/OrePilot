package com.example.orepilot.client;

import java.util.*;

record RunReport(
        UUID id,
        long started,
        long ended,
        String task,
        String status,
        String reason,
        int ticks,
        int actions,
        int stored,
        int trips,
        int supplies,
        int expansions,
        int swings,
        int shots,
        int guards,
        int retreats,
        int deaths,
        int replans,
        float minHealth,
        Map<String, Integer> cargo,
        Map<String, Integer> crafted,
        Map<String, Integer> restocked,
        int opened,
        int batches,
        int sortTrips,
        int sorted,
        int peakSlots,
        int peakItems) {
    RunReport {
        Objects.requireNonNull(id);
        Objects.requireNonNull(task);
        Objects.requireNonNull(status);
        Objects.requireNonNull(reason);
        cargo = Collections.unmodifiableMap(new TreeMap<>(cargo));
        crafted = Collections.unmodifiableMap(new TreeMap<>(crafted));
        restocked = Collections.unmodifiableMap(new TreeMap<>(restocked));
    }

    int seconds() {
        return ticks / 20;
    }

    String duration() {
        return String.format(Locale.ROOT, "%d:%02d", seconds() / 60, seconds() % 60);
    }

    String health() {
        return String.format(Locale.ROOT, "%.1f", minHealth);
    }
}

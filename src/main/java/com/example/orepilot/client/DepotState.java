package com.example.orepilot.client;

import com.example.orepilot.client.TunnelPlanner.Point;

import java.util.*;

/** Local ledger. An unregistered container can never become stock merely by being nearby. */
final class DepotState {
    record Zone(Point center, int radius) {
        Zone {
            Objects.requireNonNull(center);
            if (radius < 0 || radius > 64) throw new IllegalArgumentException("zone");
        }

        boolean contains(Point p) {
            return Math.abs(center.x() - p.x()) <= radius
                    && Math.abs(center.z() - p.z()) <= radius
                    && Math.abs(center.y() - p.y()) <= radius;
        }
    }

    record Stack(String id, String variant, int count, int max, String group) {
        boolean same(Stack other) {
            return id.equals(other.id) && variant.equals(other.variant);
        }

        Stack size(int n) {
            return new Stack(id, variant, n, max, group);
        }
    }

    static final class Bin {
        Point at, mate;
        String code, zone = "";
        boolean buffer, locked, pinned;
        int slots, free;
        long checked;
        List<Stack> stacks = new ArrayList<>();

        Bin(Point at, Point mate, String code, boolean buffer) {
            this.at = at;
            this.mate = mate;
            this.code = code;
            this.buffer = buffer;
        }

        boolean includes(Point p) {
            return at.equals(p) || mate != null && mate.equals(p);
        }

        int merge(Stack key) {
            return stacks.stream()
                    .filter(key::same)
                    .mapToInt(s -> Math.max(0, s.max() - s.count()))
                    .sum();
        }

        int quantity(String id) {
            return stacks.stream().filter(s -> s.id().equals(id)).mapToInt(Stack::count).sum();
        }

        int plain(String id) {
            return stacks.stream()
                    .filter(s -> s.id().equals(id) && s.variant().isEmpty())
                    .mapToInt(Stack::count)
                    .sum();
        }

        long used() {
            return Math.max(0, slots - free);
        }

        boolean fresh(long now) {
            return checked > 0 && now >= checked && now - checked <= 300000;
        }
    }

    static final class Build {
        int index, cursor;
        boolean placing;
        Map<String, String> palette = new LinkedHashMap<>();

        Build(int index, Map<String, String> palette) {
            this.index = index;
            this.palette.putAll(palette);
        }
    }

    record Transit(Point from, Point to, int slot, Stack stack, int baseline) {}

    transient DepotReceipt lastGet;
    DepotLayout layout;
    List<Bin> bins = new ArrayList<>();
    List<Build> units = new ArrayList<>();
    Build pending;
    Map<Integer, Transit> freight = new LinkedHashMap<>();

    boolean inTransit() {
        return !freight.isEmpty();
    }

    Map<String, Integer> reserves = new LinkedHashMap<>();
    Point supply, bench;
    boolean automatic = true;

    Bin find(Point point) {
        if (point != null) for (var bin : bins) if (bin.includes(point)) return bin;
        return null;
    }

    boolean completed(int index) {
        return units.stream().anyMatch(b -> b.index == index);
    }

    void resize(int bays, int lanes) {
        var replacement = new DepotLayout(layout.entrance(), layout.dx(), layout.dz(), bays, lanes);
        // Bay indices encode the row stride. Re-map before changing it, preserving every physical
        // point.
        var occupied = new ArrayList<>(units);
        if (pending != null) occupied.add(pending);
        for (Build b : occupied) {
            if (Math.abs(layout.lane(b.index)) > lanes || b.index % layout.bays() >= bays)
                throw TaskFailure.pause("depot_frozen");
        }
        for (Build b : occupied)
            b.index = replacement.index(layout.lane(b.index), b.index % layout.bays());
        layout = replacement;
    }

    List<Integer> availablePhases() {
        return availablePhases(DepotLayout.Expansion.AUTO);
    }

    List<Integer> availablePhases(DepotLayout.Expansion direction) {
        if (pending != null) return List.of(pending.index);
        if (layout == null) return List.of();
        if (units.isEmpty()) return List.of(0);
        var next = new ArrayList<Integer>();
        for (int lane = -layout.lanes(); lane <= layout.lanes(); lane++) {
            int i = 0;
            while (i < layout.bays() && completed(layout.index(lane, i))) i++;
            if (i >= layout.bays()) continue;
            if (i == 0 && !completed(layout.index(lane - Integer.signum(lane), 0))) continue;
            boolean accept =
                    switch (direction) {
                        case AUTO -> true;
                        case FORWARD -> i > 0;
                        case LEFT -> lane < 0 && i == 0;
                        case RIGHT -> lane > 0 && i == 0;
                    };
            if (accept) next.add(layout.index(lane, i));
        }
        next.sort(
                Comparator.comparingInt(
                        i -> {
                            int lane = layout.lane(i);
                            return direction == DepotLayout.Expansion.FORWARD
                                    ? Math.abs(lane) * 100 + i % layout.bays()
                                    : Math.abs(lane) * 4 + (i % layout.bays()) * 3;
                        }));
        return next;
    }
}

package com.example.orepilot.client;

import com.example.orepilot.client.DepotState.*;
import com.example.orepilot.client.DepotState.Stack;
import com.example.orepilot.client.TunnelPlanner.Point;

import java.util.*;

/** Deterministic shelf allocation shared by the depositor, sorter and capacity preview. */
final class DepotIndex {
    static int percent(Collection<Bin> bins) {
        long used = 0, total = 0;
        for (var bin : bins)
            if (!bin.locked && !bin.buffer) {
                used += bin.used();
                total += bin.slots;
            }
        return total == 0 ? 0 : (int) (100 * used / total);
    }

    static boolean accepts(Bin bin, Stack key) {
        String zone = bin.zone;
        if (!bin.pinned || zone.isBlank()) return true;
        if (zone.startsWith("#")) return DepotTags.contains(zone, key.id());
        return matches(zone, key);
    }

    static boolean matches(String zone, Stack key) {
        if (zone.equals("=" + key.id())
                || zone.equals(key.group())
                || zone.startsWith("@") && key.id().startsWith(zone.substring(1) + ":"))
            return true;
        return false;
    }

    static int priority(Bin bin, Stack key) {
        if (bin.locked || !accepts(bin, key)) return 100;
        if (bin.buffer) return bin.merge(key) > 0 || bin.free > 4 ? 9 : 100;
        if (bin.merge(key) > 0) return bin.pinned ? 0 : 1;
        if (bin.free < 1 && bin.checked > 0) return 100;
        if (bin.pinned) return 2;
        if (bin.zone.equals("=" + key.id())) return 3;
        if (bin.quantity(key.id()) > 0) return 4;
        if (matches(bin.zone, key)) return 5;
        if (bin.zone.isBlank()) return 6;
        return bin.zone.startsWith("=") ? 8 : 7;
    }

    record Drop(Bin bin, Stack key) {}

    /** Prefer usable merges first, then keep a menu open for every other compatible load. */
    static Drop drop(
            List<Bin> bins, Collection<Stack> groups, Point here, Set<Point> refused, Bin open) {
        Stack fallback = groups.iterator().next();
        var candidates = new LinkedHashMap<Bin, List<Stack>>();
        for (var key : groups) {
            var b = target(bins, key, here, refused).orElse(null);
            if (b != null) candidates.computeIfAbsent(b, k -> new ArrayList<>()).add(key);
        }
        long best = Long.MAX_VALUE;
        Drop result = new Drop(null, fallback);
        for (var entry : candidates.entrySet()) {
            var b = entry.getKey();
            var offered = entry.getValue();
            var k =
                    offered.stream()
                            .min(Comparator.comparingInt(s -> priority(b, s)))
                            .orElseThrow();
            int tier = b.buffer ? 2 : b.merge(k) > 0 ? 0 : 1;
            long cost =
                    tier * 1_000_000L
                            + (b == open ? -10000 : 0)
                            + here.distance(b.at) * 8L
                            - offered.size() * 60L
                            + priority(b, k);
            if (cost < best) {
                best = cost;
                result = new Drop(b, k);
            }
        }
        return result;
    }

    static Optional<Bin> target(Collection<Bin> bins, Stack key, Point from, Set<Point> skip) {
        Bin best = null;
        int rank = 100, dist = Integer.MAX_VALUE;
        for (var bin : bins) {
            if (skip.contains(bin.at)) continue;
            int r = priority(bin, key);
            if (r > rank || r >= 100) continue;
            int d = bin.at.distance(from);
            if (r < rank || d < dist || d == dist && bin.code.compareTo(best.code) < 0) {
                rank = r;
                dist = d;
                best = bin;
            }
        }
        return Optional.ofNullable(best);
    }

    static void assign(Bin bin, Stack key, Collection<Bin> bins) {
        if (bin.pinned || bin.buffer || bin.locked) return;
        int total = key.count();
        for (var b : bins) if (!b.locked) total += b.quantity(key.id());
        if (DepotZones.bulk(total, key.max()) && (bin.zone.isBlank() || matches(bin.zone, key)))
            bin.zone = "=" + key.id();
        else if (bin.zone.isBlank()) bin.zone = key.group();
    }

    static List<Bin> candidates(Collection<Bin> bins, String id, boolean plain, Point here) {
        var ranks = new IdentityHashMap<Bin, Integer>();
        for (var b : bins) ranks.put(b, plain ? b.plain(id) : b.quantity(id));
        return bins.stream()
                .filter(b -> !b.locked)
                .sorted(
                        Comparator.comparingInt((Bin b) -> -ranks.get(b))
                                .thenComparingInt(b -> b.at.distance(here))
                                .thenComparing(b -> b.code))
                .toList();
    }

    static List<Bin> search(Collection<Bin> bins, String id) {
        return bins.stream()
                .filter(b -> !b.locked && b.quantity(id) > 0)
                .sorted(
                        Comparator.comparingInt((Bin b) -> -b.quantity(id))
                                .thenComparing(b -> b.code))
                .toList();
    }

    private DepotIndex() {}
}

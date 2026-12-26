package com.example.orepilot.client;

import com.example.orepilot.client.DepotState.Bin;
import com.example.orepilot.client.DepotState.Stack;

import java.util.*;

/** Plan once per sort, reserving every destination slot before taking anything from a source. */
final class DepotBalance {
    record Move(Bin from, Bin to, Stack stack, int count) {}

    private static final class Shelf {
        final Bin bin;
        final Map<Stack, Integer> stock = new LinkedHashMap<>(), room = new HashMap<>();
        int free;

        Shelf(Bin b) {
            bin = b;
            free = b.free;
            for (var s : b.stacks) {
                var key = s.size(1);
                stock.merge(key, s.count(), Integer::sum);
                room.merge(key, Math.max(0, s.max() - s.count()), Integer::sum);
            }
        }

        int space(Stack key) {
            return room.getOrDefault(key, 0) + free * key.max();
        }

        void reserve(Stack key, int n) {
            int inStacks = room.getOrDefault(key, 0);
            int slots = Math.max(0, (n - inStacks + key.max() - 1) / key.max());
            free -= slots;
            room.put(key, inStacks + slots * key.max() - n);
        }
    }

    private static Comparator<Shelf> order(Bin source, Stack key) {
        return Comparator.comparingInt((Shelf s) -> affinity(s.bin, key))
                .thenComparingInt(s -> s.room.getOrDefault(key, 0) > 0 ? 0 : 1)
                .thenComparingInt(
                        s ->
                                !s.bin.pinned
                                        ? 0
                                        : s.bin.zone.startsWith("=")
                                                ? 0
                                                : s.bin.zone.startsWith("#") ? 1 : 2)
                .thenComparingInt(s -> source.at.distance(s.bin.at))
                .thenComparing(s -> s.bin.code);
    }

    /**
     * Pre-allocate explicit shelf capacity once, including shared free slots and compatible partial
     * stacks.
     */
    static Map<Bin, Map<Stack, Integer>> unpinned(List<Bin> bins) {
        var pins =
                bins.stream()
                        .filter(b -> !b.locked && b.pinned && !b.buffer)
                        .map(Shelf::new)
                        .toList();
        Map<Bin, Map<Stack, Integer>> remaining = new LinkedHashMap<>();
        for (var source : bins) {
            if (source.locked) continue;
            var stock = new LinkedHashMap<Stack, Integer>();
            for (var stack : source.stacks)
                if (!source.pinned || !DepotIndex.accepts(source, stack))
                    stock.merge(stack.size(1), stack.count(), Integer::sum);
            if (!pins.isEmpty())
                for (var entry : stock.entrySet()) {
                    Stack key = entry.getKey();
                    var targets =
                            pins.stream()
                                    .filter(
                                            t ->
                                                    t.bin != source
                                                            && t.space(key) > 0
                                                            && DepotIndex.accepts(t.bin, key))
                                    .sorted(order(source, key))
                                    .toList();
                    int n = entry.getValue();
                    for (var t : targets) {
                        int take = Math.min(n, t.space(key));
                        t.reserve(key, take);
                        n -= take;
                        if (n == 0) break;
                    }
                    entry.setValue(n);
                }
            stock.values().removeIf(n -> n == 0);
            remaining.put(source, stock);
        }
        return remaining;
    }

    static int affinity(Bin b, Stack key) {
        if (b.locked || b.buffer || !DepotIndex.accepts(b, key)) return 9;
        if (b.pinned) return 0;
        if (b.zone.equals("=" + key.id())) return 1;
        if (b.zone.equals(key.group())) return 2;
        if (b.zone.isEmpty()) return 3;
        return b.zone.startsWith("=") ? 5 : 4;
    }

    static void classify(Collection<Bin> bins) {
        var amounts = new HashMap<String, Integer>();
        var max = new HashMap<String, Integer>();
        var dedicated = new HashSet<String>();
        var choice = new HashMap<String, Bin>();
        var bestCount = new HashMap<String, Integer>();
        var vacant = new ArrayDeque<Bin>();
        for (var b : bins) {
            if (b.locked) continue;
            var groups = new TreeMap<String, Integer>();
            var local = new TreeMap<String, Integer>();
            for (var k : b.stacks) {
                amounts.merge(k.id(), k.count(), Integer::sum);
                max.put(k.id(), k.max());
                groups.merge(k.group(), 1, Integer::sum);
                local.merge(k.id(), 1, Integer::sum);
            }
            if (b.buffer) continue;
            if (b.zone.startsWith("=")) {
                dedicated.add(b.zone.substring(1));
                continue;
            }
            if (b.pinned) continue;
            if (b.stacks.isEmpty()) {
                if (b.zone.isBlank() && b.free > 0) vacant.add(b);
                continue;
            }
            if (b.zone.isBlank())
                b.zone =
                        groups.entrySet().stream()
                                .max(Map.Entry.comparingByValue())
                                .orElseThrow()
                                .getKey();
            var main = local.entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow();
            if (main.getValue() * 2 >= b.used()
                    && main.getValue() > bestCount.getOrDefault(main.getKey(), 0)) {
                choice.put(main.getKey(), b);
                bestCount.put(main.getKey(), main.getValue());
            }
        }
        // Keep old addresses. When a new product becomes abundant, give it the fullest matching
        // shelf.
        for (var e :
                amounts.entrySet().stream()
                        .sorted(
                                Map.Entry.<String, Integer>comparingByValue()
                                        .reversed()
                                        .thenComparing(Map.Entry.comparingByKey()))
                        .toList()) {
            var id = e.getKey();
            if (dedicated.contains(id) || !DepotZones.bulk(e.getValue(), max.get(id))) continue;
            var b = choice.get(id);
            if (b == null) b = vacant.poll();
            if (b != null) b.zone = "=" + id;
        }
    }

    static List<Move> route(List<Bin> bins, boolean overflowOnly) {
        // Do not stage overflow in a spare box while a scheduled pickup will clear its home.
        var direct = route(bins, overflowOnly, overflowOnly);
        if (!direct.isEmpty() || overflowOnly) return direct;
        return route(bins, false, true);
    }

    private static List<Move> route(List<Bin> bins, boolean overflowOnly, boolean useSpares) {
        var shelves = bins.stream().filter(b -> !b.locked).map(Shelf::new).toList();
        var vacant = new ArrayDeque<Shelf>();
        var zones = new HashMap<String, List<Shelf>>();
        var partial = new HashMap<Stack, List<Shelf>>();
        var tagRules = new ArrayList<Shelf>();
        for (var s : shelves)
            if (!s.bin.buffer) {
                if (s.bin.zone.isEmpty() && s.free > 0 && s.stock.isEmpty()) vacant.add(s);
                else zones.computeIfAbsent(s.bin.zone, x -> new ArrayList<>()).add(s);
                if (s.bin.pinned && s.bin.zone.startsWith("#")) tagRules.add(s);
                for (var e : s.room.entrySet())
                    if (e.getValue() > 0)
                        partial.computeIfAbsent(e.getKey(), x -> new ArrayList<>()).add(s);
            }
        var result = new ArrayList<Move>();
        for (var from : shelves)
            for (var entry : from.stock.entrySet()) {
                var key = entry.getKey();
                var src = from.bin;
                int before = affinity(src, key);
                if (before == 0 || overflowOnly && !src.buffer && before < 4) continue;
                int left = entry.getValue();
                var pool = new LinkedHashSet<Shelf>();
                pool.addAll(partial.getOrDefault(key, List.of()));
                pool.addAll(zones.getOrDefault("=" + key.id(), List.of()));
                pool.addAll(zones.getOrDefault(key.group(), List.of()));
                pool.addAll(zones.getOrDefault("@" + key.id().split(":")[0], List.of()));
                pool.addAll(tagRules);
                int preferred =
                        useSpares
                                ? 3
                                : zones.containsKey("=" + key.id())
                                        ? 1
                                        : zones.containsKey(key.group()) ? 2 : 3;
                var targets = new ArrayList<Shelf>();
                for (var d : pool) {
                    if (d == from || d.space(key) <= 0) continue;
                    int after = affinity(d.bin, key);
                    if (after > before || after > preferred) continue;
                    if (after == before
                            && (src.code.compareTo(d.bin.code) <= 0
                                    || d.room.getOrDefault(key, 0) == 0)) continue;
                    targets.add(d);
                }
                targets.sort(order(src, key));
                for (var target : targets) {
                    int n = Math.min(left, target.space(key));
                    if (affinity(target.bin, key) == before) {
                        int last = left % key.max();
                        if (last == 0 || last > target.room.getOrDefault(key, 0)) continue;
                        n = last;
                    }
                    if (n < 1) continue;
                    target.reserve(key, n);
                    result.add(new Move(src, target.bin, key, n));
                    left -= n;
                    if (left == 0) break;
                }
                while (useSpares && left > 0 && before >= 4 && !vacant.isEmpty()) {
                    var to = vacant.remove();
                    to.bin.zone = key.group();
                    zones.computeIfAbsent(key.group(), x -> new ArrayList<>()).add(to);
                    int n = Math.min(left, to.space(key));
                    to.reserve(key, n);
                    result.add(new Move(src, to.bin, key, n));
                    left -= n;
                }
            }
        return result;
    }

    static Optional<Move> next(List<Bin> bins, boolean overflowOnly) {
        return route(bins, overflowOnly).stream().findFirst();
    }

    private DepotBalance() {}
}

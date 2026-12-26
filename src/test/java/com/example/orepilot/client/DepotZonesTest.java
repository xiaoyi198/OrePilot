package com.example.orepilot.client;

import static org.junit.Assert.*;

import com.example.orepilot.client.DepotState.Bin;
import com.example.orepilot.client.DepotState.Stack;
import com.example.orepilot.client.TunnelPlanner.Point;

import org.junit.Test;

import java.util.*;

public class DepotZonesTest {
    @Test
    public void fuelAndFarmProduceNoLongerFallThroughToMiscellaneous() {
        assertEquals("fuel", DepotGroups.family("minecraft:coal", "other"));
        assertEquals("earth", DepotGroups.family("minecraft:gravel", "#forge:gravel"));
        assertEquals("equipment", DepotGroups.family("pack:wrench", "#forge:tools"));
        assertEquals("harvest", DepotGroups.family("pack:rice", "#forge:crops"));
        assertEquals("#forge:ingots", DepotGroups.family("pack:tin", "#forge:ingots"));
        assertEquals("@pack", DepotGroups.family("pack:coal", "@pack"));
        assertEquals("other", DepotGroups.family("minecraft:music_disc_13", "other"));
    }

    private static Bin bin(int i, int slots) {
        var bin = new Bin(new Point(i % 4, 64, i / 4), null, "C-" + i, false);
        bin.slots = bin.free = slots;
        bin.checked = 1;
        return bin;
    }

    private static Stack key(String id, int n, String group) {
        return new Stack("demo:" + id, "", n, 64, group);
    }

    private static void place(Bin bin, Stack stack) {
        assertTrue(bin.free > 0 && stack.count() > 0 && stack.count() <= stack.max());
        bin.stacks.add(stack);
        bin.free--;
    }

    private static Map<Stack, Integer> totals(List<Bin> bins) {
        Map<Stack, Integer> sums = new LinkedHashMap<>();
        for (var b : bins) for (var s : b.stacks) sums.merge(s.size(1), s.count(), Integer::sum);
        return sums;
    }

    private static void apply(DepotBalance.Move transfer) {
        int n = transfer.count();
        var key = transfer.stack();
        var src = transfer.from();
        var dest = transfer.to();
        assertNotSame(src, dest);
        assertFalse(src.locked || dest.locked || dest.buffer);
        assertTrue(DepotIndex.accepts(dest, key));
        int left = n;
        for (int i = src.stacks.size() - 1; i >= 0 && left > 0; i--) {
            var stack = src.stacks.get(i);
            if (!key.same(stack)) continue;
            int taken = Math.min(left, stack.count());
            if (taken == stack.count()) {
                src.stacks.remove(i);
                src.free++;
            } else src.stacks.set(i, stack.size(stack.count() - taken));
            left -= taken;
        }
        assertEquals(0, left);
        for (int i = 0; i < dest.stacks.size() && n > 0; i++) {
            var stack = dest.stacks.get(i);
            if (!key.same(stack)) continue;
            int moved = Math.min(n, stack.max() - stack.count());
            dest.stacks.set(i, stack.size(stack.count() + moved));
            n -= moved;
        }
        while (n > 0) {
            int moved = Math.min(key.max(), n);
            place(dest, key.size(moved));
            n -= moved;
        }
    }

    @Test
    public void aPackedRandomBayConservesVariantsAndBecomesStable() {
        for (int seed = 0; seed < 12; seed++) {
            var random = new Random(3917204L + seed);
            var bins = new ArrayList<Bin>();
            for (int i = 0; i < 44; i++) bins.add(bin(i, i == 0 ? 27 : 54));
            bins.get(1).buffer = true;
            var first = new ArrayList<Stack>();
            for (int j = 0; j < 324; j++) {
                int id = j < 87 ? j : random.nextInt(87);
                String variant = id > 83 ? "custom-" + id : "";
                int max = id == 83 ? 1 : id == 82 ? 16 : 64;
                int kind = id >= 84 ? 0 : id;
                first.add(
                        new Stack(
                                "mod:item" + kind,
                                variant,
                                1 + random.nextInt(max),
                                max,
                                "family" + (kind % 15)));
            }
            Collections.shuffle(first, random);
            for (int i = 0; i < 324; i++) place(bins.get(2 + i / 54), first.get(i));
            var expected = totals(bins);
            assertEquals(87, expected.size());
            int passes = 0;
            for (; passes < 5; passes++) {
                DepotZones.assign(bins);
                var route = DepotBalance.route(bins, false);
                if (route.isEmpty()) break;
                for (var move : route) apply(move);
                assertEquals(expected, totals(bins));
            }
            assertTrue("seed " + seed + " failed to settle", passes < 5);
            for (var k : expected.keySet())
                assertEquals(
                        "seed " + seed + " " + k,
                        1,
                        bins.stream().filter(b -> b.stacks.stream().anyMatch(k::same)).count());
            assertTrue(bins.get(1).stacks.isEmpty());
            assertTrue(DepotBalance.route(bins, false).isEmpty());
        }
    }

    @Test
    public void tagGroupsAndBulkHomesRespectPinnedAndPrivateBins() {
        var a = bin(1, 54);
        var b = bin(2, 54);
        var locked = bin(3, 54);
        var pinned = bin(4, 54);
        a.zone = "#forge:stone";
        b.zone = "#forge:stone";
        pinned.pinned = true;
        pinned.zone = "=demo:gold";
        locked.locked = true;
        locked.zone = "private";
        var ore = key("tin", 64, "#forge:ores");
        for (int i = 0; i < 6; i++) place(a, ore);
        place(a, key("gold", 6, "#forge:ingots"));
        place(b, key("stone", 20, "#forge:stone"));
        place(locked, key("gold", 16, "#forge:ingots"));
        var bins = List.of(a, b, locked, pinned);
        DepotZones.assign(bins);
        assertEquals("=demo:tin", a.zone);
        assertEquals("#forge:stone", b.zone);
        assertEquals("private", locked.zone);
        assertEquals("=demo:gold", pinned.zone);
        var moves = DepotBalance.route(bins, false);
        assertEquals(1, moves.size());
        assertSame(pinned, moves.get(0).to());
    }

    @Test
    public void itineraryFinishesOneDestinationAndFillsWithTheNext() {
        var a = bin(1, 54);
        var b = bin(2, 54);
        var c = bin(3, 54);
        var other = bin(4, 54);
        var k = key("tin", 1, "ore");
        var route =
                List.of(
                        new DepotBalance.Move(a, c, k, 63),
                        new DepotBalance.Move(b, c, k, 64),
                        new DepotBalance.Move(a, other, k, 200));
        assertEquals(List.of(c), DepotTrips.itinerary(List.of(route), a.at, 2));
        assertEquals(
                Set.of(c, other), new HashSet<>(DepotTrips.itinerary(List.of(route), a.at, 6)));
        assertTrue(DepotTrips.itinerary(List.of(), a.at, 0).isEmpty());
    }

    @Test
    public void preferOpenedShelfForAWholeGroupAndKeepBufferForPressure() {
        var a = bin(1, 54);
        var b = bin(2, 54);
        var buffer = bin(3, 54);
        var iron = key("iron", 3, "ingots");
        var gold = key("gold", 1, "ingots");
        var stone = key("stone", 8, "blocks");
        a.zone = "blocks";
        b.zone = "ingots";
        buffer.buffer = true;
        place(buffer, gold);
        assertSame(
                b,
                DepotIndex.drop(
                                List.of(a, b, buffer),
                                List.of(stone, iron, gold),
                                a.at,
                                Set.of(),
                                null)
                        .bin());
        assertSame(
                a,
                DepotIndex.drop(
                                List.of(a, b, buffer),
                                List.of(stone, iron, gold),
                                a.at,
                                Set.of(),
                                a)
                        .bin());
        place(b, gold);
        assertSame(
                b,
                DepotIndex.drop(
                                List.of(a, b, buffer),
                                List.of(stone, iron, gold),
                                a.at,
                                Set.of(),
                                a)
                        .bin());
        assertEquals(
                List.of(b, buffer, a),
                DepotIndex.candidates(List.of(a, b, buffer), gold.id(), true, a.at));
    }

    @Test
    public void replayTheSixFullDoubleChestsAfterExpansion() throws java.io.IOException {
        var bins = new ArrayList<Bin>();
        try (var stream = getClass().getResourceAsStream("/warehouse/packed-bay.tsv")) {
            assertNotNull(stream);
            for (String row :
                    new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)
                            .lines()
                            .toList()) {
                if (row.startsWith("#")) continue;
                var parts = row.split("\t");
                var at =
                        new Point(
                                Integer.parseInt(parts[1]),
                                Integer.parseInt(parts[2]),
                                Integer.parseInt(parts[3]));
                var b = new Bin(at, null, parts[0], parts[0].equals("IN"));
                b.free = b.slots = Integer.parseInt(parts[4]);
                b.checked = 1;
                for (int i = 5; i < parts.length; i++) {
                    var entry = parts[i].split(",");
                    place(
                            b,
                            new Stack(
                                    entry[0],
                                    entry[1],
                                    Integer.parseInt(entry[2]),
                                    Integer.parseInt(entry[3]),
                                    DepotGroups.family(entry[0], entry[4])));
                }
                bins.add(b);
            }
        }
        assertEquals(44, bins.size());
        var expected = totals(bins);
        assertEquals(87, expected.size());
        assertEquals(11266, expected.values().stream().mapToInt(n -> n).sum());
        for (var b : bins) {
            var groups = totals(List.of(b));
            b.stacks.clear();
            b.free = b.slots;
            for (var e : groups.entrySet()) {
                var k = e.getKey();
                for (int q = e.getValue(); q > 0; q -= k.max())
                    place(b, k.size(Math.min(q, k.max())));
            }
        }
        int sweeps = 0, relocated = 0;
        for (; sweeps < 4; sweeps++) {
            DepotZones.assign(bins);
            var route = DepotBalance.route(bins, false);
            if (route.isEmpty()) break;
            for (var m : route) {
                apply(m);
                relocated += m.count();
            }
            assertEquals(expected, totals(bins));
        }
        assertTrue("Did not settle", sweeps < 4);
        assertTrue(bins.get(1).stacks.isEmpty());
        long used = bins.stream().filter(b -> !b.stacks.isEmpty()).count();
        System.out.println(
                "Packed bay replay | passes="
                        + sweeps
                        + " | items moved="
                        + relocated
                        + " | shelves="
                        + used);
        for (var k : expected.keySet())
            assertEquals(
                    k.toString(),
                    1,
                    bins.stream().filter(b -> b.stacks.stream().anyMatch(k::same)).count());
        assertTrue(used <= 23);
        assertEquals(224, bins.stream().mapToLong(Bin::used).sum());
        DepotZones.assign(bins);
        assertTrue(DepotBalance.route(bins, false).isEmpty());
    }
}

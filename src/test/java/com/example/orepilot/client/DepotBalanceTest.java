package com.example.orepilot.client;

import static org.junit.Assert.*;

import com.example.orepilot.client.DepotState.Bin;
import com.example.orepilot.client.DepotState.Stack;
import com.example.orepilot.client.TunnelPlanner.Point;

import org.junit.Test;

import java.util.*;

public class DepotBalanceTest {
    private Stack stack(String id, String nbt, int n) {
        return new Stack(id, nbt, n, 64, "blocks");
    }

    private final Stack ore = stack("tin:ore", "", 5);

    private Bin bin(int x, Stack... keys) {
        var b = new Bin(new Point(x, 20, 0), null, "S-" + x, false);
        b.slots = 27;
        b.stacks.addAll(Arrays.asList(keys));
        b.free = 27 - keys.length;
        b.checked = 1;
        return b;
    }

    @Test
    public void aFartherMergeWinsOnlyForMatchingVariants() {
        var nearby = bin(1, stack("tin:ore", "named", 58));
        var far = bin(7, ore.size(59));
        var boxes = List.of(nearby, far);
        assertEquals(0, nearby.merge(ore));
        assertEquals(5, far.merge(ore));
        assertSame(far, DepotIndex.target(boxes, ore, nearby.at, Set.of()).orElseThrow());
        assertSame(nearby, DepotIndex.target(boxes, ore, nearby.at, Set.of(far.at)).orElseThrow());
        far.locked = true;
        assertEquals(List.of(nearby), DepotIndex.search(boxes, ore.id()));
    }

    @Test
    public void bulkStockGetsDedicatedShelfWithoutRetaggingPinnedDestinations() {
        var a = bin(1, ore.size(64), ore.size(64), ore.size(64), ore.size(64), ore.size(64));
        var b = bin(2, ore.size(64));
        b.zone = "@tin";
        b.pinned = true;
        DepotBalance.classify(List.of(a, b));
        assertEquals("=tin:ore", a.zone);
        assertEquals("@tin", b.zone);
        assertTrue(DepotIndex.accepts(b, ore));
        assertFalse(DepotIndex.accepts(b, stack("wood:plank", "", 1)));
    }

    @Test
    public void stableTransfersDoNotPingPongOrMoveDifferentVariants() {
        var a = bin(1, ore.size(58));
        var b = bin(2, ore.size(6));
        var bins = List.of(a, b);
        DepotBalance.classify(bins);
        var m = DepotBalance.next(bins, false).orElseThrow();
        assertSame(a, m.to());
        assertSame(b, m.from());
        assertEquals(6, m.count());
        b.stacks.set(0, stack("tin:ore", "different", 6));
        assertTrue(DepotBalance.next(bins, false).isEmpty());
        a.stacks.set(0, ore.size(64));
        b.stacks.clear();
        assertTrue(DepotBalance.next(bins, false).isEmpty());
    }

    @Test
    public void bufferAndLockNeverInflateCapacity() {
        var a = bin(1, ore);
        a.free = 2;
        var b = bin(2);
        b.locked = true;
        var c = bin(3);
        c.buffer = true;
        assertEquals(92, DepotIndex.percent(List.of(a, b, c)));
        assertEquals(0, DepotIndex.percent(List.of(b, c)));
        a.free = 0;
        assertEquals(100, DepotIndex.percent(List.of(a, b, c)));
        assertSame(a, DepotIndex.target(List.of(a, b, c), ore, a.at, Set.of()).orElseThrow());
    }

    @Test
    public void localRebalanceOnlyDrainsOverflow() {
        var a = bin(1, ore);
        a.buffer = true;
        var b = bin(2);
        var c = bin(3, ore.size(59));
        c.locked = true;
        var m = DepotBalance.next(List.of(a, b, c), true).orElseThrow();
        assertSame(a, m.from());
        assertSame(b, m.to());
        assertEquals(5, m.count());
    }
}

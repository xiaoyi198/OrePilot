package com.example.orepilot.client;

import static com.example.orepilot.client.DepotLayout.Kind.*;

import static org.junit.Assert.*;

import com.example.orepilot.client.TunnelPlanner.Point;

import org.junit.Test;

import java.util.*;

public class DepotLayoutTest {
    @Test
    public void rotatedAlignedModulesNeverBlockTheAisleOrOverlap() {
        for (int[] dir : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            var plan = new DepotLayout(new Point(-14, -33, 42), dir[0], dir[1], 6, 3);
            var seen = new HashSet<Point>();
            var ids = new HashSet<String>();
            for (int i = 0; i < plan.limit(); i++) {
                var phase = plan.phase(i);
                assertEquals(i == 0 ? 7 : 6, phase.pairs().size());
                for (var pair : phase.pairs()) {
                    assertEquals(1, pair.first().distance(pair.second()));
                    assertTrue(ids.add(pair.label()));
                }
                for (var part : phase.parts()) {
                    var p = part.at();
                    assertTrue(plan.inside(p));
                    assertTrue(seen.add(p));
                    if (part.kind() != FLOOR && part.kind() != ROOF && part.kind() != LIGHT) {
                        assertTrue(plan.v(p) > 2);
                        int u = plan.u(p) - phase.lane() * 4;
                        assertTrue(u == -1 || u == 2);
                    }
                }
                for (int v = phase.start(); v <= phase.end(); v++)
                    for (int u = -1; u <= 2; u++) {
                        assertTrue(seen.contains(plan.at(u + phase.lane() * 4, 0, v)));
                        assertTrue(seen.contains(plan.at(u + phase.lane() * 4, 5, v)));
                    }
                for (var pair : phase.pairs()) {
                    assertFalse(
                            seen.contains(
                                    new Point(
                                            pair.first().x(),
                                            plan.entrance().y() + 4,
                                            pair.first().z())));
                    assertFalse(
                            seen.contains(
                                    new Point(
                                            pair.second().x(),
                                            plan.entrance().y() + 4,
                                            pair.second().z())));
                }
            }
        }
    }

    @Test
    public void reservedAndLockedStacksAreNeverAssignedToTheFrame() {
        var plan = new DepotLayout(new Point(0, 0, 0), 1, 0, 2, 1);
        var cost = plan.phase(1).costs();
        var stock =
                DepotPalette.usable(
                        Map.of("stone", 44, "deepslate", 36, "iron", 1000),
                        Map.of("stone", 12),
                        Set.of("iron"));
        var choice = DepotPalette.select(cost, stock);
        assertTrue(choice.complete());
        assertEquals("deepslate", choice.bands().get("floor/9"));
        var amounts = plan.phase(1).required(choice.bands(), 0);
        assertFalse(amounts.containsKey("iron"));
        assertEquals(16, (int) amounts.get("stone") + amounts.get("deepslate"));
        assertTrue(amounts.get("stone") <= 8 && amounts.get("deepslate") <= 12);
        assertEquals(12, (int) amounts.get("minecraft:chest"));
        assertFalse(DepotPalette.select(cost, Map.of("a", 4, "b", 4)).complete());
    }

    @Test
    public void lateralRowsShareOneAisleAndCannotJumpAGap() {
        var d = new DepotState();
        d.layout = new DepotLayout(new Point(0, 0, 0), 0, -1, 3, 2);
        assertEquals(List.of(0), d.availablePhases());
        d.units.add(new DepotState.Build(0, Map.of()));
        assertEquals(List.of(3), d.availablePhases(DepotLayout.Expansion.LEFT));
        assertEquals(List.of(6), d.availablePhases(DepotLayout.Expansion.RIGHT));
        assertEquals(List.of(1), d.availablePhases(DepotLayout.Expansion.FORWARD));
        d.units.add(new DepotState.Build(3, Map.of()));
        assertEquals(List.of(9), d.availablePhases(DepotLayout.Expansion.LEFT));
    }

    @Test
    public void smallRemaindersCanShareAGroupAndSurviveResume() {
        var phase = new DepotLayout(new Point(0, 0, 0), 1, 0, 3, 1).phase(1);
        var stock = Map.of("a", 3, "b", 3, "c", 3, "d", 3, "e", 3, "f", 1);
        var plan = DepotPalette.select(phase.costs(), stock);
        assertTrue(plan.complete());
        var remaining = new TreeMap<>(stock);
        for (int i = 0; i < phase.parts().size(); i++) {
            var needed = phase.required(plan.bands(), i);
            for (var id : stock.keySet())
                assertEquals(remaining.get(id), needed.getOrDefault(id, 0));
            var id = phase.parts().get(i).material(plan.bands());
            if (remaining.containsKey(id)) remaining.merge(id, -1, Integer::sum);
        }
        assertEquals(0, remaining.values().stream().mapToInt(i -> i).sum());
        assertEquals(
                Map.of("b", 5, "c", 3),
                DepotPalette.untouched(Map.of("a", 1, "b", 8, "c", 3), Map.of("a", 4, "b", 3)));
    }

    @Test
    public void wideningAndExtendingKeepsEveryCompletedAddress() {
        var d = new DepotState();
        var original = d.layout = new DepotLayout(new Point(15, 63, 8), 0, 1, 3, 1);
        for (int i = 0; i < original.limit() - 1; i++)
            d.units.add(new DepotState.Build(i, Map.of()));
        d.pending = new DepotState.Build(8, Map.of("floor/7", "stone"));
        d.pending.cursor = 4;
        d.resize(10, 3);
        var all = new ArrayList<>(d.units);
        all.add(d.pending);
        for (int i = 0; i < all.size(); i++) {
            int shifted = all.get(i).index;
            assertEquals(original.label(i), d.layout.label(shifted));
            assertEquals(original.phase(i).parts(), d.layout.phase(shifted).parts());
            assertEquals(original.phase(i).pairs(), d.layout.phase(shifted).pairs());
        }
        assertEquals(4, d.pending.cursor);
        assertEquals("stone", d.pending.palette.get("floor/7"));
    }
}

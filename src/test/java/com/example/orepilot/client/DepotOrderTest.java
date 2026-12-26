package com.example.orepilot.client;

import static org.junit.Assert.*;

import com.example.orepilot.client.DepotState.Stack;

import org.junit.Test;

import java.util.*;

public class DepotOrderTest {
    private static Stack item(String id, String variant, int count) {
        return new Stack(id, variant, count, 64, "other");
    }

    @Test
    public void groupsVariantsAndPacksGapsWithoutChangingAnyStack() {
        var red = item("coal", "red", 24);
        var blue = item("coal", "blue", 24);
        var normal = item("coal", "", 64);
        var stone = item("stone", "", 64);
        var test = new ArrayList<>(Arrays.asList(null, normal, red, null, stone, blue, normal));
        var original = new ArrayList<>(test);
        var steps = DepotOrder.arrange(test);
        assertEquals(original, test);
        for (var step : steps) Collections.swap(test, step.source(), step.target());
        assertEquals(Arrays.asList(normal, normal, blue, red, stone, null, null), test);
        assertTrue(DepotOrder.arrange(test).isEmpty());
    }

    @Test
    public void avoidsBreakingCorrectDuplicates() {
        var a = item("ore", "", 64);
        var b = item("dirt", "", 1);
        var steps = DepotOrder.arrange(List.of(b, a, a));
        assertEquals(List.of(new DepotOrder.Switch(2, 0)), steps);
    }

    @Test
    public void anyBatchBoundaryCanResumeAndNoItemLeavesTheShelf() {
        Random r = new Random(3917204);
        for (int n = 0; n < 500; n++) {
            List<Stack> slots = new ArrayList<>();
            for (int i = 0; i < 54; i++)
                slots.add(
                        r.nextInt(5) == 0
                                ? null
                                : item(
                                        "id" + r.nextInt(9),
                                        "" + r.nextInt(2),
                                        r.nextBoolean() ? 64 : r.nextInt(63) + 1));
            Map<Stack, Integer> initial = counts(slots);
            int moves = 0;
            while (true) {
                var steps = DepotOrder.arrange(slots);
                if (steps.isEmpty()) break;
                for (var step : steps.subList(0, Math.min(steps.size(), 1 + r.nextInt(6)))) {
                    assertTrue(step.target() < step.source());
                    assertNotNull(slots.get(step.source()));
                    Collections.swap(slots, step.source(), step.target());
                    assertTrue(++moves <= 53);
                }
            }
            assertEquals(initial, counts(slots));
            boolean gap = false;
            var seen = new HashSet<String>();
            String prev = "";
            for (var s : slots) {
                if (s == null) {
                    gap = true;
                    continue;
                }
                assertFalse(gap);
                if (!prev.equals(s.id())) assertTrue(seen.add(s.id()));
                prev = s.id();
            }
        }
    }

    private static Map<Stack, Integer> counts(List<Stack> slots) {
        var table = new HashMap<Stack, Integer>();
        for (var s : slots) table.merge(s, 1, Integer::sum);
        return table;
    }
}

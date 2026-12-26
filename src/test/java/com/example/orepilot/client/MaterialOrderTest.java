package com.example.orepilot.client;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class MaterialOrderTest {
    private final MaterialOrder order =
            new MaterialOrder(
                    new MaterialPlanner.Result(
                            Map.of("gem", 2, "plank", 4),
                            Map.of("gem", 8),
                            Map.of(),
                            Map.of(),
                            Map.of(
                                    "gem",
                                    new MaterialPlanner.Source(List.of("ore"), HarvestMode.DROPS)),
                            0));

    @Test
    public void doesNotCountInventoryTwice() {
        assertEquals(8, order.missing("gem", Map.of("gem", 2)));
        assertEquals(5, order.missing("gem", Map.of("gem", 5)));
        order.deposit("gem", 5);
        assertEquals(5, order.missing("gem", Map.of()));
        assertNull(order.next(Map.of("gem", 5)));
    }

    @Test
    public void detectsConsumedIntermediatesAndUnexpectedLoss() {
        assertEquals("plank", order.lost(Map.of("plank", 3)));
        order.deposit("plank", 4);
        assertNull(order.lost(Map.of()));
        assertEquals("gem", order.next(Map.of()));
    }
}

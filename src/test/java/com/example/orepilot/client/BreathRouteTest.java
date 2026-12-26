package com.example.orepilot.client;

import static com.example.orepilot.client.BreathRoute.Cell.*;

import static org.junit.Assert.*;

import com.example.orepilot.client.TunnelPlanner.Point;

import org.junit.Test;

public class BreathRouteTest {
    private final Point at = new Point(0, 50, 0);

    @Test
    public void risesThroughOpenWater() {
        assertEquals(
                at.offset(0, 1, 0),
                BreathRoute.next(at, p -> p.y() > 53 ? AIR : WATER).orElseThrow());
    }

    @Test
    public void swimsOutFromUnderAnOverhang() {
        assertEquals(
                at.offset(-1, 0, 0),
                BreathRoute.next(
                                at,
                                p -> {
                                    if (p.y() <= 50) return WATER;
                                    return p.x() <= -2 ? AIR : BLOCKED;
                                })
                        .orElseThrow());
    }

    @Test
    public void neverSteersThroughSolidFloorOrLava() {
        assertTrue(BreathRoute.next(at, p -> p.y() == 50 && p.x() != 0 ? AIR : BLOCKED).isEmpty());
        assertTrue(
                BreathRoute.next(at, p -> p.x() == -5 ? AIR : p.x() == -1 ? BLOCKED : WATER)
                        .isEmpty());
    }
}

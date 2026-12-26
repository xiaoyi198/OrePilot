package com.example.orepilot.client;

import static com.example.orepilot.client.TunnelPlanner.Point;

import static org.junit.Assert.*;

import org.junit.Test;

public class EscapePlannerTest {
    private final Point home = new Point(0, 61, 0);
    private final Point player = new Point(5, 61, 0);
    private final Point source = new Point(6, 62, 1);

    @Test
    public void dryBaseBeatsStoppingInFrontOfTheLava() {
        var choice =
                EscapePlanner.destination(
                        player, source, home, 6, p -> p.y() == 61 && p.x() < 6, p -> true);
        assertEquals(home, choice.orElseThrow());
    }

    @Test
    public void neverWalksOffAnEdgeOrDigsThroughWalls() {
        var choice =
                EscapePlanner.destination(
                        player,
                        source,
                        home,
                        6,
                        p -> p.y() == 61 && p.z() == 0 && p.x() > 2 && p.x() < 6,
                        p -> true);
        assertTrue(choice.isEmpty());
        assertTrue(
                EscapePlanner.destination(player, source, home, 6, p -> false, p -> true)
                        .isEmpty());
    }

    @Test
    public void takesAReachableUphillExit() {
        var choice =
                EscapePlanner.destination(
                        player,
                        source,
                        home,
                        6,
                        p -> p.z() == 0 && p.y() == 62 && p.x() <= 4,
                        p -> true);
        assertEquals(new Point(0, 62, 0), choice.orElseThrow());
        assertTrue(
                EscapePlanner.destination(
                                player,
                                source,
                                home,
                                6,
                                p -> p.z() == 0 && p.y() == 62 && p.x() <= 4,
                                p -> false)
                        .isEmpty());
    }
}

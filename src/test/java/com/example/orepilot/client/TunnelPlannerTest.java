package com.example.orepilot.client;

import static com.example.orepilot.client.TunnelPlanner.Cell.*;

import static org.junit.Assert.*;

import com.example.orepilot.client.TunnelPlanner.Point;

import org.junit.Test;

import java.util.*;
import java.util.function.Function;

public class TunnelPlannerTest {
    private static final Point ORIGIN = new Point(0, 0, 0);

    private List<Point> solve(Point goal, Function<Point, TunnelPlanner.Cell> terrain) {
        var search = new TunnelPlanner(ORIGIN, goal, terrain);
        List<Point> route;
        int ticks = 0;
        while ((route = search.advance(50)) == null) assertTrue(++ticks < 500);
        return route;
    }

    @Test
    public void flatTunnelTurnsOnce() {
        var path = solve(new Point(12, 0, -7), p -> ROCK);
        assertEquals(20, path.size());
        assertEquals(5, TunnelPlanner.waypoints(path).size());
        for (Point p : path) assertEquals(0, p.y());
    }

    @Test
    public void descendingDoesNotDigStraightDown() {
        var path = solve(new Point(0, -12, 0), p -> ROCK);
        assertFalse(path.isEmpty());
        for (int i = 1; i < path.size(); i++) {
            assertEquals(1, path.get(i).flat(path.get(i - 1)));
            assertTrue(path.get(i).rise(path.get(i - 1)) <= 1);
        }
    }

    @Test
    public void hairpinsCannotRemoveStepsOnTheReturnPath() {
        for (int height : new int[] {-18, 18}) {
            var path = solve(new Point(0, height, 0), p -> ROCK);
            assertFalse(path.isEmpty());
            for (int i = 1; i < path.size(); i++) {
                for (int j = 0; j < i; j++) {
                    if (path.get(i).flat(path.get(j)) == 0)
                        assertTrue(path.get(i).rise(path.get(j)) > 3);
                }
            }
        }
    }

    @Test
    public void avoidsProtectedColumnAndFluid() {
        var path =
                solve(new Point(7, 0, 0), p -> p.x() == 3 && Math.abs(p.z()) <= 1 ? DANGER : ROCK);
        assertTrue(path.size() >= 12);
        assertTrue(path.stream().noneMatch(p -> p.x() == 3 && Math.abs(p.z()) <= 1));
    }

    @Test
    public void noRouteWithNoSupport() {
        assertTrue(solve(new Point(3, 0, 0), p -> OPEN).isEmpty());
    }

    @Test
    public void prefersGalleryThroughStone() {
        var path =
                solve(
                        new Point(10, 0, 0),
                        p ->
                                p.y() < 0
                                        ? FLOOR_ONLY
                                        : (p.z() == 1 || p.x() == 10 || p.x() == 0) && p.y() <= 1
                                                ? OPEN
                                                : ROCK);
        assertTrue(path.stream().anyMatch(p -> p.z() == 1));
    }

    @Test
    public void diagonalSeamBeatsALoneTarget() {
        var choice =
                VeinSelector.choose(
                                ORIGIN,
                                List.of(
                                        new Point(-4, 0, 0),
                                        new Point(5, 0, 0),
                                        new Point(6, 1, 1),
                                        new Point(7, 2, 1),
                                        new Point(7, 3, 1),
                                        new Point(7, 4, 1)))
                        .orElseThrow();
        assertEquals(5, choice.size());
        assertEquals(new Point(5, 0, 0), choice.entry());
    }
}

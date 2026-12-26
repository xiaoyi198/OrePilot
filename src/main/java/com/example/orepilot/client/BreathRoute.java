package com.example.orepilot.client;

import com.example.orepilot.client.TunnelPlanner.Point;

import java.util.*;
import java.util.function.Function;

/** Find a short swim to breathable space. Unknown cells, lava and solids are never traversed. */
final class BreathRoute {
    enum Cell {
        AIR,
        WATER,
        BLOCKED
    }

    private record Step(Point p, Point first, int distance) {}

    private static final int[][] MOVES = {{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}};

    static Optional<Point> next(Point eye, Function<Point, Cell> read) {
        var frontier = new ArrayDeque<Step>();
        var seen = new HashSet<Point>();
        var cells = new HashMap<Point, Cell>();
        frontier.add(new Step(eye, null, 0));
        seen.add(eye);
        while (!frontier.isEmpty() && seen.size() <= 480) {
            var cur = frontier.remove();
            if (cur.distance >= 14) continue;
            for (int[] v : MOVES) {
                var dest = cur.p.offset(v[0], v[1], v[2]);
                if (dest.flat(eye) > 6 || !seen.add(dest)) continue;
                var cell = cells.computeIfAbsent(dest, read);
                if (cell == Cell.BLOCKED
                        || cells.computeIfAbsent(dest.offset(0, -1, 0), read) == Cell.BLOCKED)
                    continue;
                var step = cur.first == null ? dest : cur.first;
                if (cell == Cell.AIR) return Optional.of(step);
                frontier.addLast(new Step(dest, step, cur.distance + 1));
            }
        }
        return Optional.empty();
    }

    private BreathRoute() {}
}

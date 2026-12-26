package com.example.orepilot.client;

import static com.example.orepilot.client.TunnelPlanner.Point;

import java.util.*;
import java.util.function.Predicate;

/** Find dry, walkable ground beyond a short fluid front, with no digging or bridging. */
final class EscapePlanner {
    private static final int[][] DELTAS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};

    static Optional<Point> destination(
            Point here,
            Point source,
            Point home,
            int separation,
            Predicate<Point> safe,
            Predicate<Point> clear) {
        record Visit(Point pos, int steps) {}
        var todo = new ArrayDeque<Visit>();
        todo.addLast(new Visit(here, 0));
        var seen = new HashSet<Point>();
        seen.add(here);
        Point best = null;
        double bestValue = -Double.MAX_VALUE;
        while (!todo.isEmpty() && seen.size() < 700) {
            var current = todo.removeFirst();
            Point at = current.pos();
            double distance = distance(source, at);
            if (current.steps() > 0 && distance >= separation) {
                double value =
                        -current.steps() * 3.0
                                - Math.min(30, at.distance(home)) * 0.7
                                + Math.min(2, at.y() - here.y());
                if (value > bestValue) {
                    bestValue = value;
                    best = at;
                }
                continue;
            }
            if (current.steps() >= separation + 6) continue;
            for (var dir : DELTAS)
                for (int dy : new int[] {0, 1, -1}) {
                    var next = at.offset(dir[0], dy, dir[1]);
                    if (seen.contains(next) || !safe.test(next)) continue;
                    if (dy != 0 && !clear.test((dy > 0 ? at : next).offset(0, 2, 0))) continue;
                    // Do not run towards the source or descend into the predicted flow.
                    if (distance(next, source) + 0.6 < Math.min(3, distance)
                            || dy < 0 && next.y() < here.y() && distance < 4) continue;
                    seen.add(next);
                    todo.addLast(new Visit(next, current.steps() + 1));
                }
        }
        return Optional.ofNullable(best);
    }

    private static double distance(Point a, Point b) {
        return Math.hypot(a.x() - b.x(), a.z() - b.z());
    }

    private EscapePlanner() {}
}

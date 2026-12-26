package com.example.orepilot.client;

import com.example.orepilot.client.TunnelPlanner.Point;

import java.util.*;

/** Group 26-connected ore blocks. Prefer a nearby seam over an isolated block a little closer. */
final class VeinSelector {
    record Vein(Point entry, int size, int score, List<Point> blocks) {}

    static Optional<Vein> choose(Point start, Collection<Point> candidates) {
        Set<Point> todo = new LinkedHashSet<>(candidates);
        Vein best = null;
        ArrayDeque<Point> frontier = new ArrayDeque<>();
        for (Point seed : candidates) {
            if (!todo.remove(seed)) continue;
            List<Point> vein = new ArrayList<>();
            frontier.add(seed);
            Point entry = seed;
            int cost = Integer.MAX_VALUE;
            while (!frontier.isEmpty()) {
                Point p = frontier.remove();
                vein.add(p);
                int approach = travelCost(start, p);
                if (approach < cost) {
                    entry = p;
                    cost = approach;
                }
                for (int x = -1; x <= 1; x++)
                    for (int y = -1; y <= 1; y++)
                        for (int z = -1; z <= 1; z++) {
                            Point n = p.offset(x, y, z);
                            if (todo.remove(n)) frontier.add(n);
                        }
            }
            int score = cost - Math.min(vein.size() - 1, 12) * 3;
            if (best == null || score < best.score)
                best = new Vein(entry, vein.size(), score, vein);
        }
        return Optional.ofNullable(best);
    }

    static int travelCost(Point start, Point target) {
        int dy = start.rise(target);
        return 10 * Math.max(start.flat(target), dy) + 12 * dy;
    }

    private VeinSelector() {}
}

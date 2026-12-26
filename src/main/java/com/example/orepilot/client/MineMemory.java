package com.example.orepilot.client;

import com.example.orepilot.client.TunnelPlanner.Point;

import java.util.*;

/**
 * New search volumes are selected independently from navigation. Revisiting an open passage on the
 * way home is fine, deliberately prospecting the same area is not.
 */
final class MineMemory {
    private static final int MAX_SECTIONS = 32768, MAX_SITES = 4096, MAX_POINTS = 8192;
    private final LinkedHashSet<Point> empty = new LinkedHashSet<>();
    private final LinkedHashSet<Point> visited = new LinkedHashSet<>();
    private final LinkedHashSet<Point> mined = new LinkedHashSet<>();
    private final LinkedHashSet<Point> galleries = new LinkedHashSet<>();
    private transient boolean dirty;

    static Point section(Point p) {
        return new Point(p.x() >> 4, p.y() >> 4, p.z() >> 4);
    }

    static Point site(Point p) {
        return new Point(
                Math.floorDiv(p.x(), 12), Math.floorDiv(p.y(), 8), Math.floorDiv(p.z(), 12));
    }

    boolean empty(Point p) {
        return empty.contains(section(p));
    }

    boolean mined(Point p) {
        return mined.contains(p);
    }

    boolean seen(Point p) {
        return visited.contains(site(p));
    }

    boolean gallery(Point p) {
        return galleries.contains(p);
    }

    void markEmpty(Point p) {
        add(empty, section(p), MAX_SECTIONS);
    }

    void reopen(Point p) {
        if (empty.remove(section(p))) dirty = true;
    }

    void markMined(Point p) {
        add(mined, p, MAX_POINTS);
    }

    void visit(Point p) {
        add(visited, site(p), MAX_SITES);
    }

    void walk(Point p) {
        add(galleries, p, MAX_POINTS);
    }

    private void add(LinkedHashSet<Point> set, Point p, int limit) {
        if (set.add(p)) {
            dirty = true;
            while (set.size() > limit) set.remove(set.iterator().next());
        }
    }

    boolean dirty() {
        return dirty;
    }

    void saved() {
        dirty = false;
    }

    int sites() {
        return visited.size();
    }

    int cleared() {
        return mined.size();
    }

    int sections() {
        return empty.size();
    }

    int steps() {
        return galleries.size();
    }

    /**
     * Continue down the heading first, then open a parallel branch. Search up to four rings so a
     * restart near home can traverse old galleries towards a new frontier.
     */
    List<Point> frontiers(Point from, int dx, int dz, int y) {
        List<Point> choices = new ArrayList<>();
        for (int along = -4; along <= 4; along++) {
            for (int side = -4; side <= 4; side++) {
                if (along == 0 && side == 0 || Math.abs(along) + Math.abs(side) > 4) continue;
                int offset = Math.max(-10, Math.min(10, y - from.y()));
                Point candidate =
                        from.offset(
                                12 * (dx * along - dz * side),
                                offset,
                                12 * (dz * along + dx * side));
                if (!seen(candidate)) choices.add(candidate);
            }
        }
        choices.sort(
                Comparator.comparingInt(
                        candidate -> {
                            int x = candidate.x() - from.x(), z = candidate.z() - from.z();
                            int along = x * dx + z * dz, side = z * dx - x * dz;
                            return Math.abs(along) + Math.abs(side) * 2 + (along < 0 ? 36 : 0);
                        }));
        return choices;
    }
}

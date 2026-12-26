package com.example.orepilot.client;

import java.util.*;
import java.util.function.Function;

/**
 * Incremental, cardinal, two-block-high tunnel search. Independent of Minecraft and its path
 * executor.
 */
final class TunnelPlanner {
    record Point(int x, int y, int z) {
        Point offset(int dx, int dy, int dz) {
            return new Point(x + dx, y + dy, z + dz);
        }

        int flat(Point to) {
            return Math.abs(x - to.x) + Math.abs(z - to.z);
        }

        int rise(Point to) {
            return Math.abs(y - to.y);
        }

        int distance(Point to) {
            return flat(to) + rise(to);
        }
    }

    enum Cell {
        OPEN,
        ROCK,
        FLOOR_ONLY,
        DANGER;

        boolean floor() {
            return this == ROCK || this == FLOOR_ONLY;
        }

        boolean passable() {
            return this == ROCK || this == OPEN;
        }
    }

    private record Node(Point pos, int heading, int grade, int cost, int estimate, Node parent) {}

    private static final int[][] DIRECTIONS = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
    private static final int[] GRADES = {0, -1, 1};
    private static final int MAX_NODES = 6000;
    private final PriorityQueue<Node> queue =
            new PriorityQueue<>(
                    Comparator.comparingInt(Node::estimate)
                            .thenComparing(Comparator.comparingInt(Node::cost).reversed()));
    private final Map<Point, Integer> best = new HashMap<>();
    private final Map<Point, Cell> cells = new HashMap<>();
    private final Function<Point, Cell> terrain;
    private final Point target;
    private final java.util.function.Predicate<Point> gallery;
    private int visits;
    private List<Point> route;

    TunnelPlanner(Point start, Point target, Function<Point, Cell> terrain) {
        this(start, target, terrain, p -> false);
    }

    TunnelPlanner(
            Point start,
            Point target,
            Function<Point, Cell> terrain,
            java.util.function.Predicate<Point> gallery) {
        this.gallery = gallery;
        this.terrain = terrain;
        this.target = target;
        queue.add(new Node(start, -1, 0, 0, 0, null));
        best.put(start, 0);
    }

    /** null while working, an empty list for an unreachable target. */
    List<Point> advance(int budget) {
        if (route != null) return route;
        while (!queue.isEmpty() && visits < MAX_NODES) {
            if (budget-- <= 0) return null;
            Node node = queue.remove();
            if (node.cost > best.get(node.pos)) continue;
            visits++;
            if (node.pos.equals(target)) return route = reconstruct(node);
            for (int dir = 0; dir < 4; dir++) {
                for (int dy : GRADES) expand(node, dir, dy);
            }
        }
        return route = List.of();
    }

    private Cell cell(Point point) {
        return cells.computeIfAbsent(point, terrain);
    }

    private void expand(Node from, int dir, int dy) {
        Point next = from.pos.offset(DIRECTIONS[dir][0], dy, DIRECTIONS[dir][1]);
        int cost = from.cost + 10 + (dy == 0 ? 0 : 7);
        if (from.heading >= 0 && dir != from.heading) cost += 14;
        if (dy != from.grade) cost += 6;
        int known = best.getOrDefault(next, Integer.MAX_VALUE);
        if (cost >= known || !cell(next.offset(0, -1, 0)).floor()) return;

        Cell feet = cell(next);
        Cell head = cell(next.offset(0, 1, 0));
        if (!feet.passable() || !head.passable()) return;
        if (feet == Cell.OPEN && head == Cell.OPEN && gallery.test(next)) cost -= 3;
        if (feet == Cell.ROCK) cost += 9;
        if (head == Cell.ROCK) cost += 9;
        if (dy != 0) {
            Cell clearance = cell((dy > 0 ? from.pos : next).offset(0, 2, 0));
            if (!clearance.passable()) return;
            if (clearance == Cell.ROCK) cost += 9;
        }
        if (cost >= known) return;
        // An ascending turn cannot stand on the space we just excavated. A descending
        // hairpin would erase the return staircase. Keep a solid layer between galleries.
        for (Node n = from.parent; n != null; n = n.parent) {
            if (n.pos.x == next.x && n.pos.z == next.z && n.pos.rise(next) <= 3) return;
        }
        best.put(next, cost);
        int height = next.rise(target);
        // A modest bias toward the goal bounds search in large volumes of uniform stone.
        int weight = feet == Cell.OPEN && head == Cell.OPEN ? 13 : 28;
        int estimate = cost + weight * Math.max(next.flat(target), height) + 12 * height;
        queue.add(new Node(next, dir, dy, cost, estimate, from));
    }

    private static List<Point> reconstruct(Node node) {
        LinkedList<Point> result = new LinkedList<>();
        while (node != null) {
            result.addFirst(node.pos);
            node = node.parent;
        }
        return result;
    }

    /** Never cut across a turn or a landing. Short segments keep the executor close to the plan. */
    static List<Point> waypoints(List<Point> path) {
        List<Point> result = new ArrayList<>();
        int run = 0;
        for (int i = 1; i < path.size(); i++) {
            Point a = path.get(i - 1), b = path.get(i);
            int dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z;
            if (++run >= (dy == 0 ? 5 : 2)
                    || i + 1 == path.size()
                    || !b.offset(dx, dy, dz).equals(path.get(i + 1))) {
                result.add(b);
                run = 0;
            }
        }
        return result;
    }
}

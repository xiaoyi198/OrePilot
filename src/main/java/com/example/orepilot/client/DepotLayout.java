package com.example.orepilot.client;

import com.example.orepilot.client.TunnelPlanner.Point;

import java.util.*;

/**
 * A two-wide cross aisle feeds four-wide rows. Three stacked double chests on each side of a bay.
 */
record DepotLayout(Point entrance, int dx, int dz, int bays, int lanes) {
    static final int WIDTH = 4, STRIDE = 4, MAX_BAYS = 10, MAX_LANES = 3;

    enum Kind {
        FLOOR,
        POST,
        ROOF,
        LIGHT,
        CHEST,
        SUPPLY,
        BENCH
    }

    enum Expansion {
        AUTO,
        LEFT,
        RIGHT,
        FORWARD
    }

    record Part(Point at, Kind kind, String band, int facing, int ordinal) {
        Part(Point at, Kind kind, String band, int facing) {
            this(at, kind, band, facing, 0);
        }

        String material(Map<String, String> palette) {
            return palette.getOrDefault(band + "~" + ordinal, palette.getOrDefault(band, band));
        }
    }

    record Pair(Point first, Point second, String label, boolean buffer) {}

    record Phase(int index, int lane, int start, int end, List<Part> parts, List<Pair> pairs) {
        Map<String, Integer> costs() {
            var counts = new LinkedHashMap<String, Integer>();
            for (var p : parts) counts.merge(p.band(), 1, Integer::sum);
            return counts;
        }

        Map<String, Integer> required(Map<String, String> palette, int cursor) {
            var needed = new LinkedHashMap<String, Integer>();
            for (int i = cursor; i < parts.size(); i++) {
                var part = parts.get(i);
                needed.merge(part.material(palette), 1, Integer::sum);
            }
            return needed;
        }
    }

    DepotLayout {
        Objects.requireNonNull(entrance);
        if (Math.abs(dx) + Math.abs(dz) != 1
                || Math.abs(dx) > 1
                || Math.abs(dz) > 1
                || bays < 1
                || bays > MAX_BAYS
                || lanes < 0
                || lanes > MAX_LANES)
            throw new IllegalArgumentException("Invalid warehouse bounds");
    }

    Point at(int u, int y, int v) {
        return entrance.offset(dx * v - dz * u, y, dz * v + dx * u);
    }

    int u(Point p) {
        return (p.z() - entrance.z()) * dx - (p.x() - entrance.x()) * dz;
    }

    int v(Point p) {
        return (p.x() - entrance.x()) * dx + (p.z() - entrance.z()) * dz;
    }

    int width() {
        return WIDTH * (lanes * 2 + 1);
    }

    int length() {
        return 6 + 2 * bays;
    }

    int limit() {
        return bays * (lanes * 2 + 1);
    }

    int lane(int index) {
        int n = index / bays;
        return n % 2 == 0 ? n / 2 : -(n + 1) / 2;
    }

    int index(int lane, int bay) {
        return (lane < 0 ? -lane * 2 - 1 : lane * 2) * bays + bay;
    }

    boolean inside(Point p) {
        return u(p) >= -1 - lanes * STRIDE
                && u(p) <= 2 + lanes * STRIDE
                && v(p) >= 0
                && v(p) <= length()
                && p.y() >= entrance.y() - 1
                && p.y() <= entrance.y() + 5;
    }

    String label(int index) {
        int lane = lane(index);
        return (lane == 0 ? "C" : lane < 0 ? "L" + (-lane) : "R" + lane)
                + "-"
                + String.format(Locale.ROOT, "%02d", index % bays + 1);
    }

    Phase phase(int index) {
        if (index < 0 || index >= limit())
            throw new IllegalArgumentException("No such warehouse bay");
        int lane = lane(index), bay = index % bays, u = lane * STRIDE;
        int end = (lane == 0 ? 6 : 2) + 2 * (bay + 1);
        int start = bay == 0 ? 1 : end - 1;
        var parts = new ArrayList<Part>();
        var pairs = new ArrayList<Pair>();
        for (int v = start; v <= end; v++)
            strip(parts, u, v, 0, Kind.FLOOR, (v - start) % 2 == 0 ? 1 : -1);

        if (index == 0) {
            // A single permanent service stair lets the player build the first overhead cap.
            for (int y = 1; y <= 4; y++)
                for (int v = 2 + y; v <= 6; v++)
                    parts.add(new Part(at(-1, y, v), Kind.POST, "step/" + y, 0, v - 2 - y));
            for (int v = 6; v >= 1; v--) strip(parts, u, v, 5, Kind.ROOF, v % 2 == 0 ? 1 : -1);
            strip(parts, u, 7, 5, Kind.ROOF, -1);
            strip(parts, u, 8, 5, Kind.ROOF, 1);
        } else {
            for (int v = start; v <= end; v++) {
                int first = bay == 0 && lane < 0 ? -1 : 1;
                strip(parts, u, v, 5, Kind.ROOF, (v - start) % 2 == 0 ? first : -first);
            }
        }
        if (bay == 0) parts.add(new Part(at(u, 1, 2), Kind.LIGHT, "minecraft:torch", 0));
        if (index == 0) {
            parts.add(new Part(at(-1, 2, 3), Kind.LIGHT, "minecraft:torch", 0));
            parts.add(new Part(at(2, 1, 5), Kind.BENCH, "minecraft:crafting_table", 0));
            parts.add(new Part(at(2, 1, 6), Kind.SUPPLY, "minecraft:chest", 1));
            pair(parts, pairs, 2, 1, 3, 1, "IN", true);
        }
        if (bay % 2 == 0) parts.add(new Part(at(u + 1, 1, end), Kind.LIGHT, "minecraft:torch", 0));
        for (int side : new int[] {-1, 1})
            for (int y = 1; y <= 3; y++)
                pair(
                        parts,
                        pairs,
                        u + (side < 0 ? -1 : 2),
                        y,
                        end - 1,
                        side,
                        label(index) + (side < 0 ? "-L" : "-R") + y,
                        false);
        return new Phase(index, lane, start, end, List.copyOf(parts), List.copyOf(pairs));
    }

    private void strip(List<Part> parts, int u, int v, int y, Kind kind, int sign) {
        for (int i = 0; i < 4; i++)
            parts.add(
                    new Part(
                            at(u + (sign > 0 ? i - 1 : 2 - i), y, v),
                            kind,
                            (y == 0 ? "floor/" : "roof/") + v,
                            0,
                            i));
    }

    private void pair(
            List<Part> parts,
            List<Pair> pairs,
            int u,
            int y,
            int v,
            int side,
            String code,
            boolean buffer) {
        var a = at(u, y, v);
        var b = at(u, y, v + 1);
        pairs.add(new Pair(a, b, code, buffer));
        parts.add(new Part(a, Kind.CHEST, "minecraft:chest", side));
        parts.add(new Part(b, Kind.CHEST, "minecraft:chest", side));
    }
}

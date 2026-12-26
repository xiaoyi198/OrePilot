package com.example.orepilot.client;

import com.example.orepilot.client.TunnelPlanner.Point;

import java.util.*;

/** A frozen work area. Moving the player's view or returning for supplies never moves it. */
record FieldSpec(
        Kind kind,
        Point origin,
        int dx,
        int dz,
        int size,
        int amount,
        String item,
        Point source,
        Point destination,
        boolean replant) {
    enum Kind {
        TIMBER,
        FARM,
        TUNNEL,
        ROAD,
        FILL,
        BREED,
        HAUL;

        int maxSize() {
            return switch (this) {
                case TUNNEL, ROAD -> 256;
                case FILL -> 15;
                case FARM, TIMBER, BREED -> 24;
                case HAUL -> 1;
            };
        }

        boolean area() {
            return this == FARM || this == TIMBER || this == BREED;
        }

        boolean construction() {
            return this == TUNNEL || this == ROAD || this == FILL;
        }

        boolean needsItem() {
            return this == ROAD || this == FILL || this == HAUL;
        }
    }

    FieldSpec {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(origin);
        if (Math.abs(dx) + Math.abs(dz) != 1
                || Math.abs(dx) > 1
                || Math.abs(dz) > 1
                || size < 1
                || size > kind.maxSize()
                || amount < 1
                || amount > 65536
                || kind.needsItem() && (item == null || item.isBlank())
                || kind == Kind.HAUL
                        && (source == null || destination == null || source.equals(destination)))
            throw new IllegalArgumentException("Invalid field task");
    }

    Point ahead(int distance, int right, int height) {
        return origin.offset(dx * distance - dz * right, height, dz * distance + dx * right);
    }

    int cells() {
        return kind == Kind.FILL ? size * size : size;
    }

    Point cell(int index) {
        if (index < 0 || index >= cells()) throw new IndexOutOfBoundsException(index);
        if (kind == Kind.FILL) {
            int row = index / size;
            int col = index % size;
            if (row % 2 == 1) col = size - 1 - col;
            return ahead(row + 1, col - size / 2, -1);
        }
        return ahead(index + 1, 0, 0);
    }

    boolean within(Point at) {
        long x = (long) at.x() - origin.x(), z = (long) at.z() - origin.z();
        return x * x + z * z <= (long) size * size;
    }
}

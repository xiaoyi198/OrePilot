package com.example.orepilot.client;

import com.example.orepilot.client.TunnelPlanner.Point;

import java.util.*;

/** Checkpoints belonging to an invocation, independent of its disposable navigation session. */
final class FieldTask {
    final FieldSpec spec;
    final Set<UUID> fed = new HashSet<>();
    final Set<Point> skipped = new HashSet<>();
    int progress, cursor, changed, transported;
    int initial = -1;
    Point planting;
    String sapling;
    String facing;
    int waitingCount = -1;
    boolean delivering;
    UUID first, second;

    FieldTask(FieldSpec spec) {
        this.spec = spec;
    }

    boolean hauling() {
        return spec.kind() == FieldSpec.Kind.HAUL;
    }

    int limit() {
        if (spec.kind().construction()) return spec.cells();
        return spec.amount();
    }
}

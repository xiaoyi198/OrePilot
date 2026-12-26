package com.example.orepilot.client;

import static com.example.orepilot.client.FieldSpec.Kind.*;

import static org.junit.Assert.*;

import com.example.orepilot.client.TunnelPlanner.Point;

import org.junit.Test;

import java.util.*;

public class FieldSpecTest {
    private final Point start = new Point(-80, 65, 40);

    @Test
    public void fillStaysBelowAndInFrontAndWalksEachCellOnce() {
        for (int[] dir : new int[][] {{-1, 0}, {1, 0}, {0, -1}, {0, 1}}) {
            var op = new FieldSpec(FILL, start, dir[0], dir[1], 5, 1, "stone", null, null, false);
            Set<Point> cells = new HashSet<>();
            for (int i = 0; i < op.cells(); i++) {
                Point at = op.cell(i);
                assertTrue(cells.add(at));
                assertEquals(64, at.y());
                int distance = (at.x() - start.x()) * dir[0] + (at.z() - start.z()) * dir[1];
                assertTrue(distance >= 1 && distance <= 5);
                if (i > 0) assertEquals(1, op.cell(i - 1).distance(at));
            }
            assertEquals(25, cells.size());
        }
    }

    @Test
    public void tunnelStartsOneBlockAheadAndNeverMovesAfterReturn() {
        var task = new FieldSpec(TUNNEL, start, 0, -1, 32, 1, "", null, null, false);
        assertEquals(start.offset(0, 0, -1), task.cell(0));
        assertEquals(start.offset(0, 0, -32), task.cell(31));
    }

    @Test(expected = IllegalArgumentException.class)
    public void noSameChestTransport() {
        new FieldSpec(HAUL, start, 1, 0, 1, 64, "a", start, start, false);
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsUnboundedAreas() {
        new FieldSpec(FARM, start, 0, -1, 50000, 2, "", null, null, true);
    }
}

package com.example.orepilot.client;

import static org.junit.Assert.*;

import org.junit.Test;

public class SplitClicksTest {
    private int replay(int source, int dest, int max, int n) {
        var path = SplitClicks.plan(source, dest, max, max, n, true);
        int[] slots = {source, dest};
        int cursor = 0;
        for (int op : path) {
            int i = op / 2;
            boolean right = op % 2 == 1;
            int move =
                    cursor == 0
                            ? -(right ? (slots[i] + 1) / 2 : slots[i])
                            : Math.min(max - slots[i], right ? 1 : cursor);
            assertNotEquals(0, move);
            slots[i] += move;
            cursor -= move;
            assertTrue(cursor >= 0 && cursor <= max);
            assertTrue(slots[i] >= 0 && slots[i] <= max);
            assertEquals(source + dest, slots[0] + slots[1] + cursor);
        }
        assertEquals(0, cursor);
        assertEquals(source - n, slots[0]);
        assertEquals(dest + n, slots[1]);
        return path.length;
    }

    @Test
    public void commonSplitsRequireFewClicks() {
        assertEquals(2, replay(64, 0, 64, 32));
        assertEquals(4, replay(64, 0, 64, 16));
        assertEquals(3, replay(64, 0, 64, 63));
        assertEquals(3, replay(64, 60, 64, 4));
    }

    @Test
    public void splitAndTopUpNeverTouchAnotherSlotOrLeaveACursorStack() {
        for (int max : new int[] {1, 16, 64})
            for (int a = 1; a <= max; a++)
                for (int b = 0; b < max; b += max == 64 ? 7 : 1)
                    for (int i = 1; i <= Math.min(a, max - b); i++) replay(a, b, max, i);
    }
}

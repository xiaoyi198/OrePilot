package com.example.orepilot.client;

import static com.example.orepilot.client.StallMonitor.Action.*;

import static org.junit.Assert.*;

import org.junit.Test;

public class StallMonitorTest {
    @Test
    public void oscillationIsBounded() {
        var guard = new StallMonitor();
        assertEquals(OK, guard.inspect(0, 1, 0, 600, 1));
        assertEquals(OK, guard.inspect(20, 2, 0, 600, 1));
        for (int t = 21; t < 620; t++) assertEquals(OK, guard.inspect(t, 1 + t % 2, 0, 600, 1));
        assertEquals(REPLAN, guard.inspect(620, 1, 0, 600, 1));
        assertEquals(STOP, guard.inspect(1220, 2, 0, 600, 1));
    }

    @Test
    public void progressAndPlannedWaitsAreSafe() {
        var guard = new StallMonitor();
        assertEquals(OK, guard.inspect(0, 1, 0, 100, 1));
        guard.hold(75000);
        assertEquals(OK, guard.inspect(75010, 1, 0, 100, 1));
        assertEquals(OK, guard.inspect(75080, 1, 1, 100, 1));
        assertEquals(OK, guard.inspect(75160, 1, 1, 100, 1));
        assertEquals(OK, guard.inspect(75190, 2, 1, 100, 1));
        assertEquals(REPLAN, guard.inspect(75290, 1, 1, 100, 1));
    }
}

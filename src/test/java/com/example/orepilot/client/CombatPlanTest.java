package com.example.orepilot.client;

import static com.example.orepilot.client.CombatPlan.*;
import static com.example.orepilot.client.CombatPlan.Move.*;

import static org.junit.Assert.*;

import org.junit.Test;

public class CombatPlanTest {
    private final Ready prepared = new Ready(true, true, true, true, false, false);
    private final Ready noShield = new Ready(true, false, false, true, false, false);
    private final Danger near = new Danger(2, false, false, false, false, true, false, 1);

    @Test
    public void adjacentEnemyDoesNotOverrideDanger() {
        assertEquals(SWING, decide(near, prepared));
        assertEquals(FLEE, decide(near, new Ready(true, true, true, true, true, false)));
        assertEquals(FLEE, decide(near, new Ready(true, true, true, true, false, true)));
        assertEquals(
                FLEE, decide(new Danger(2, false, false, false, false, true, false, 4), prepared));
        assertEquals(
                FLEE, decide(new Danger(2, false, false, false, true, true, false, 1), prepared));
    }

    @Test
    public void arrowsAndCooldownRespectShields() {
        assertEquals(BLOCK, decide(near, new Ready(true, true, false, false, false, false)));
        var arrow = new Danger(9, false, false, true, false, false, true, 0);
        assertEquals(BLOCK, decide(arrow, prepared));
        assertEquals(FLEE, decide(arrow, noShield));
        assertEquals(
                SHOOT, decide(new Danger(9, false, false, true, false, false, false, 0), prepared));
    }

    @Test
    public void neverChargeAChargedCreeper() {
        var danger = new Danger(2, true, true, false, false, true, false, 1);
        assertEquals(BLOCK, decide(danger, prepared));
        assertEquals(FLEE, decide(danger, noShield));
        assertEquals(
                KITE, decide(new Danger(4, true, false, false, false, false, false, 1), prepared));
        assertEquals(
                SHOOT, decide(new Danger(8, true, false, false, false, false, false, 0), prepared));
        assertTrue(
                score(4, true, true, false, false, false)
                        > score(1, false, false, false, false, true));
    }
}

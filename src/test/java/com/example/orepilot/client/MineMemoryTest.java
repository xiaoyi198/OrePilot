package com.example.orepilot.client;

import static org.junit.Assert.*;

import com.example.orepilot.client.TunnelPlanner.Point;
import com.google.gson.Gson;

import org.junit.Test;

import java.nio.file.*;
import java.util.*;

public class MineMemoryTest {
    @Test
    public void negativeSectionsAndSurveyOriginsRemainDistinct() {
        var map = new MineMemory();
        map.markEmpty(new Point(-16, -32, 0));
        assertTrue(map.empty(new Point(-1, -17, 15)));
        assertFalse(map.empty(new Point(0, -17, 15)));
        assertFalse(map.empty(new Point(-17, -17, 15)));
        assertFalse(map.empty(new Point(-1, -33, 15)));
        map.visit(new Point(-12, -8, -12));
        assertTrue(map.seen(new Point(-1, -1, -1)));
        assertFalse(map.seen(new Point(0, 0, 0)));
    }

    @Test
    public void changedPaletteReopensEmptySectionWithoutRevisitingMinedSpots() {
        var map = new MineMemory();
        Point old = new Point(-8, 61, 2), next = new Point(-11, 61, 3);
        map.markMined(old);
        map.markEmpty(old);
        map.saved();
        map.reopen(next);
        assertTrue(map.dirty());
        assertFalse(map.empty(old));
        assertTrue(map.mined(old));
        assertFalse(map.mined(next));
    }

    @Test
    public void restartingNearHomePrefersANewFrontier() {
        var here = new Point(-12, -20, 40);
        var map = new MineMemory();
        map.visit(here);
        Point next = map.frontiers(here, 0, -1, -20).get(0);
        assertEquals(here.offset(0, 0, -12), next);
        map.visit(next);
        map.markMined(next);
        map.walk(here);
        var saved = new Gson().fromJson(new Gson().toJson(map), MineMemory.class);
        assertTrue(saved.mined(next));
        assertTrue(saved.gallery(here));
        assertFalse(saved.dirty());
        assertFalse(saved.frontiers(here, 0, -1, -20).contains(next));
        assertTrue(saved.frontiers(here, 0, -1, -20).stream().noneMatch(saved::seen));
    }

    @Test
    public void pathsAreScopedAndCannotEscapeTheConfigDirectory() {
        var cfg = Path.of("config");
        var a = WorldFiles.path(cfg, "memory", "a", "nether", "gold");
        for (var other :
                List.of(
                        WorldFiles.path(cfg, "memory", "a", "overworld", "gold"),
                        WorldFiles.path(cfg, "memory", "b", "nether", "gold"),
                        WorldFiles.path(cfg, "memory", "a", "nether", "iron"),
                        WorldFiles.path(cfg, "memory", "../../foo", "nether", "../.."))) {
            assertNotEquals(a, other);
            assertTrue(other.normalize().startsWith(cfg.resolve("orepilot/memory")));
        }
    }
}

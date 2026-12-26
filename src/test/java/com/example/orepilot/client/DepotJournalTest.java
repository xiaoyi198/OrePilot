package com.example.orepilot.client;

import static org.junit.Assert.*;

import com.example.orepilot.client.DepotState.Stack;
import com.example.orepilot.client.DepotState.Transit;
import com.example.orepilot.client.TunnelPlanner.Point;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.*;
import java.util.*;

public class DepotJournalTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static Transit line(int slot, int n, int personal) {
        var start = new Point(1, 10, -1);
        return new Transit(
                start,
                start.offset(1, 0, 0),
                slot,
                new Stack("mod:tin", "nbt", n, 64, "#forge:ingots"),
                personal);
    }

    @Test
    public void crashBetweenClicksRetainsExactReceiptsAndLeavesTheCatalogueAlone()
            throws Exception {
        var file = tmp.newFile("shelves.json").toPath();
        Files.writeString(file, "catalogue");
        assertTrue(DepotJournal.read(file).isEmpty());
        var freight = new LinkedHashMap<Integer, Transit>();
        for (int i = 0; i < 36; i++) {
            freight.put(i, line(i, 64 - i, i));
            assertTrue(new DepotJournal("home", freight).save(file));
            assertEquals(freight, DepotJournal.read(file).orElseThrow().freight());
        }
        var log = DepotJournal.read(file).orElseThrow();
        assertEquals("home", log.origin());
        freight.clear();
        assertEquals(36, log.freight().size());
        assertEquals(29, log.freight().get(35).stack().count());
        DepotJournal.clear(file);
        assertTrue(DepotJournal.read(file).isEmpty());
        assertEquals("catalogue", Files.readString(file));
    }

    @Test
    public void refuseOvercommitAndMismatchedSlots() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new DepotJournal("a", Map.of(0, line(3, 1, 0))));
        assertThrows(
                IllegalArgumentException.class,
                () -> new DepotJournal("a", Map.of(0, line(0, 59, 6))));
        assertThrows(
                IllegalArgumentException.class,
                () -> new DepotJournal("a", Map.of(36, line(36, 1, 0))));
    }
}

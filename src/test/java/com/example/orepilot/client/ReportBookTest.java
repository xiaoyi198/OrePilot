package com.example.orepilot.client;

import static org.junit.Assert.*;

import com.google.gson.Gson;

import org.junit.Test;

import java.util.*;

public class ReportBookTest {
    @Test
    public void resumedFreightCountsOnceAndRetainsItsPeak() {
        var log = new RunLog();
        log.shipment(5, 277);
        log.shipment(3, 130);
        var report = log.snapshot("DEPOT_SORT", "DONE", "", 23, 277, 0);
        assertEquals(5, report.peakSlots());
        assertEquals(277, report.peakItems());
        assertEquals(1, report.sortTrips());
    }

    @Test
    public void carryRemainderWithoutSplittingFourOtherStacks() {
        assertTrue(DepotTrips.fit(21, 5, 64, true) < DepotTrips.fit(21, 0, 64, false));
        assertTrue(DepotTrips.fit(64, 0, 64, false) < DepotTrips.fit(64, 5, 64, true));
        assertTrue(DepotTrips.fit(64, 0, 64, false) < DepotTrips.fit(64, 0, 64, true));
        assertTrue(DepotTrips.fit(64, 1, 64, false) < DepotTrips.fit(64, 12, 64, false));
        assertEquals(Integer.MAX_VALUE, DepotTrips.fit(64, 64, 64, false));
    }

    @Test
    public void resumeReplacesReportAndPreservesHistory() {
        RunLog log = new RunLog();
        log.observe(20);
        log.observe(12.5f);
        log.observe(19);
        log.stored("minecraft:coal", 3);
        var paused = log.snapshot("MINE", "PAUSED", "stuck", 320, 5, 3);
        log.stored("minecraft:coal", 4);
        log.crafted("minecraft:iron_pickaxe", 1);
        var done = log.snapshot("MINE", "DONE", "", 2380, 8, 7);
        var book = new ReportBook().append(paused).append(done);
        assertEquals(Integer.valueOf(3), paused.cargo().get("minecraft:coal"));
        assertEquals(1, book.jobs().size());
        assertEquals("12.5", book.jobs().get(0).health());
        assertEquals("1:59", done.duration());
        assertEquals(book, new Gson().fromJson(new Gson().toJson(book), ReportBook.class));
        for (int n = 0; n < 120; n++)
            book = book.append(new RunLog().snapshot("MINE", "DONE", "", n, 0, 0));
        assertEquals(100, book.jobs().size());
        assertEquals(20, book.jobs().get(99).ticks());
    }

    @Test
    public void exportQuotesFormulaPrefixesAndPunctuation() {
        var book =
                new ReportBook()
                        .append(
                                new RunLog()
                                        .snapshot("ORDER", "PAUSED", "=SUM(1,2)\"OK\"", 60, 0, 0));
        String csv = book.csv(true);
        assertTrue(csv.startsWith("\uFEFF"));
        assertTrue(csv.contains("\"'=SUM(1,2)\"\"OK\"\"\""));
        assertTrue(book.csv(false).contains("Min health"));
    }

    @Test
    public void storagePerformanceAndOlderHistoryAreCompatible() {
        var log = new RunLog();
        log.shipment(31, 1513);
        log.shipment(12, 700);
        log.shipmentDone();
        log.shipment(20, 1600);
        log.opened = 53;
        log.batches = 134;
        log.sorted = 3113;
        var report = log.snapshot("DEPOT_SORT", "DONE", "", 400, 3113, 0);
        assertEquals(31, report.peakSlots());
        assertEquals(1600, report.peakItems());
        assertEquals(2, report.sortTrips());
        var gson = new Gson();
        var old = gson.toJsonTree(report).getAsJsonObject();
        for (String key :
                List.of("opened", "batches", "sortTrips", "sorted", "peakSlots", "peakItems"))
            old.remove(key);
        var legacy = gson.fromJson(old, RunReport.class);
        assertEquals(0, legacy.peakSlots());
        assertTrue(new ReportBook().append(report).csv(true).contains("跨箱转移件数"));
    }
}

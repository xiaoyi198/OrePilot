package com.example.orepilot.client;

import static com.example.orepilot.client.RunPlan.Mode;

import static org.junit.Assert.*;

import com.example.orepilot.config.MiningProfile;
import com.google.gson.Gson;

import org.junit.Test;

import java.time.*;
import java.util.*;

public class JobQueueTest {
    private final MiningProfile profile = new MiningProfile("minecraft:overworld");

    private QueuedJob job(Mode mode) {
        return QueuedJob.draft(profile, mode, null, Map.of(), false, null);
    }

    @Test
    public void scheduleUsesStrictLocalClockAndRelativeMinutes() {
        var now = ZonedDateTime.parse("2026-12-26T17:18:30+08:00");
        assertEquals(now.toInstant(), JobTiming.next("", now));
        assertEquals(now.plusMinutes(30).toInstant(), JobTiming.next("+30", now));
        assertEquals(
                now.plusDays(1).minusHours(1).withSecond(0).toInstant(),
                JobTiming.next("16:18", now));
        assertFalse(JobTiming.next("17:18", now).isAfter(now.toInstant()));
        for (var bad : List.of("24:20", "1:30", "23:65", "-7", "+10081", "17:30:02"))
            assertThrows(RuntimeException.class, () -> JobTiming.next(bad, now));
    }

    @Test
    public void loadCannotArmAndRepeatsAreFinite() {
        var first = job(Mode.MINE).schedule(5, 100, 3, 1, false);
        var second = job(Mode.DEPOSIT);
        var queue = new JobQueue().append(first).append(second);
        var json = new Gson().toJson(queue);
        assertFalse(json.contains("armed"));
        assertEquals(queue, new Gson().fromJson(json, JobQueue.class));
        assertEquals(first, queue.at(0));
        assertEquals(first, queue.move(0, 1).at(1));
        assertThrows(IllegalStateException.class, () -> queue.finish(second, 5000));
        var next = queue.finish(first, 5000);
        assertEquals(second, next.at(0));
        assertEquals(2, next.at(1).repeats());
        assertEquals(65000, next.at(1).notBefore());
        var pending = next.finish(second, 20000);
        assertEquals(Mode.WAIT, pending.at(0).stage(64999, false));
        assertEquals(Mode.MINE, pending.at(0).stage(65000, false));
        var last = pending.finish(pending.at(0), 85000);
        assertEquals(0, last.finish(last.at(0), 150000).size());
    }

    @Test
    public void demandsUseFreshStockAndChangedBasesAreRejected() {
        var first =
                QueuedJob.draft(
                        profile, Mode.ORDER, null, Map.of("minecraft:coal_block", 4), true, null);
        assertEquals(Mode.AUDIT, first.stage(1, false));
        assertEquals(Mode.ORDER, first.stage(1, true));
        var second = job(Mode.MINE);
        profile.oreTargets.add("minecraft:gold_ore");
        assertFalse(second.matches(profile));
        assertTrue(first.matches(profile));
        profile.homePosition = "changed";
        assertFalse(first.matches(profile));
        assertThrows(
                IllegalArgumentException.class, () -> new JobQueue().append(first).append(first));
        assertThrows(IllegalArgumentException.class, () -> first.schedule(1, 0, 2, 0, true));
        assertThrows(IllegalArgumentException.class, () -> job(Mode.ORDER));
        assertThrows(IllegalArgumentException.class, () -> job(Mode.WAIT));
    }

    @Test
    public void buildingSitesRoundTripButCannotLoop() {
        var at = new TunnelPlanner.Point(1, 61, -3);
        var work = new FieldSpec(FieldSpec.Kind.TUNNEL, at, 0, 1, 30, 1, "", null, null, true);
        var entry = QueuedJob.draft(profile, Mode.FIELD, work, Map.of(), false, null);
        assertEquals(entry, new Gson().fromJson(new Gson().toJson(entry), QueuedJob.class));
        assertThrows(IllegalArgumentException.class, () -> entry.schedule(2, 0, 2, 10, false));
    }

    @Test
    public void scheduledSortingStaysBoundToTheOriginalWarehouse() {
        profile.homePosition = "home";
        profile.depotOrigin = "warehouse";
        var task = job(Mode.DEPOT).schedule(0, 100, 3, 3, false);
        var saved = new Gson().fromJson(new Gson().toJson(task), QueuedJob.class);
        assertTrue(saved.matches(profile));
        assertEquals(Mode.DEPOT, saved.stage(100L, false));
        assertEquals(Mode.WAIT, saved.stage(98L, false));
        profile.depotOrigin = "another";
        assertFalse(task.again(200).matches(profile));
    }
}

package com.example.orepilot.client;

import net.minecraft.client.Minecraft;

import java.util.*;

/**
 * The material planner only counts plain, unreserved stack contents verified in a registered menu.
 */
final class Stocktake {
    private DepotIO io;
    private DepotIO.Survey survey;
    int opened, slots, free;
    final Map<String, Integer> items = new LinkedHashMap<>();

    boolean tick(Minecraft mc, StationAccess access, RunPlan plan) {
        if (io == null) {
            io = new DepotIO(mc, access, plan);
            if (io.bins.isEmpty()) throw TaskFailure.pause("no_warehouse");
            survey = new DepotIO.Survey(io, true, false);
        }
        boolean done = survey.tick(io);
        opened = io.bins.size() - survey.remaining();
        slots = free = 0;
        for (int i = 0; i < opened; i++) {
            var bin = io.bins.get(i);
            slots += bin.slots;
            free += bin.free;
        }
        if (!done) return false;
        items.putAll(DepotPalette.usable(io.stock(), io.depot.reserves, Set.of()));
        return true;
    }
}

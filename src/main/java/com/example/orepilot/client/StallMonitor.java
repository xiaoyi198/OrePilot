package com.example.orepilot.client;

import java.util.LinkedHashSet;

/** Revisiting the same two cells and toggling task states do not count as useful progress. */
final class StallMonitor {
    enum Action {
        OK,
        REPLAN,
        STOP
    }

    private final LinkedHashSet<Long> visited = new LinkedHashSet<>();
    private long milestone = Long.MIN_VALUE;
    private int lastProgress, retries;
    private static final int TRACKED_CELLS = 2048;

    Action inspect(int clock, long position, long completed, int delay, int retryBudget) {
        if (milestone != completed) {
            milestone = completed;
            visited.clear();
        }
        if (visited.add(position)) {
            if (visited.size() > TRACKED_CELLS) visited.remove(visited.iterator().next());
            lastProgress = clock;
            retries = 0;
            return Action.OK;
        }
        if (clock - lastProgress < delay) return Action.OK;
        lastProgress = clock;
        if (++retries > retryBudget) return Action.STOP;
        return Action.REPLAN;
    }

    void hold(int clock) {
        lastProgress = clock;
    }
}

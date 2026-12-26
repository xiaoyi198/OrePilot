package com.example.orepilot.client;

import static com.example.orepilot.client.RunPlan.Mode;

import com.example.orepilot.config.MiningProfile;

import java.util.*;

/** Declarative jobs only. No pasted command or script can run from the schedule. */
record QueuedJob(
        UUID id,
        Mode mode,
        String home,
        int minutes,
        long notBefore,
        int repeats,
        int interval,
        FieldSpec field,
        Map<String, Integer> goals,
        boolean countStock,
        TunnelPlanner.Point plot,
        List<String> targets,
        String harvestMode,
        int minY,
        int maxY,
        String depot) {
    QueuedJob {
        Objects.requireNonNull(id);
        Objects.requireNonNull(mode);
        Objects.requireNonNull(home);
        goals = Collections.unmodifiableMap(new LinkedHashMap<>(goals));
        targets = List.copyOf(targets);
        if (depot == null) depot = "";
        if (mode == Mode.WAIT
                || mode == Mode.AUDIT
                || minutes < 0
                || minutes > 1440
                || notBefore < 0
                || repeats < 1
                || repeats > 99
                || interval < 0
                || interval > 10080
                || repeats > 1 && interval < 1
                || (mode == Mode.FIELD) != (field != null)
                || (mode == Mode.ORDER) != (!goals.isEmpty())
                || goals.size() > DemandText.MAX_LINES
                || goals.entrySet().stream()
                        .anyMatch(
                                e ->
                                        !DemandText.validKey(e.getKey())
                                                || e.getValue() == null
                                                || e.getValue() < 1
                                                || e.getValue() > DemandText.MAX_COUNT)
                || mode != Mode.ORDER && (countStock || plot != null)
                || plot != null && repeats > 1
                || field != null && field.kind().construction() && repeats > 1)
            throw new IllegalArgumentException("Invalid queue entry");
    }

    static QueuedJob draft(
            MiningProfile profile,
            Mode mode,
            FieldSpec field,
            Map<String, Integer> goals,
            boolean audit,
            TunnelPlanner.Point plot) {
        boolean mine = mode == Mode.MINE;
        int minutes =
                (mine || mode == Mode.ORDER || mode == Mode.FIELD) ? profile.durationMinutes : 0;
        return new QueuedJob(
                UUID.randomUUID(),
                mode,
                profile.homePosition,
                minutes,
                0,
                1,
                0,
                field,
                goals,
                audit,
                plot,
                mine ? profile.oreTargets : List.of(),
                profile.harvestMode,
                profile.minY,
                profile.maxY,
                mode == Mode.DEPOT ? origin(profile) : "");
    }

    QueuedJob schedule(int minutes, long start, int repeats, int interval, boolean audit) {
        return new QueuedJob(
                id,
                mode,
                home,
                minutes,
                start,
                repeats,
                interval,
                field,
                goals,
                audit,
                plot,
                targets,
                harvestMode,
                minY,
                maxY,
                depot);
    }

    QueuedJob again(long now) {
        if (repeats <= 1) throw new IllegalStateException("No repeats");
        return schedule(
                minutes, Math.addExact(now, interval * 60_000L), repeats - 1, interval, countStock);
    }

    private static String origin(MiningProfile profile) {
        return profile.depotOrigin.isBlank() ? profile.homePosition : profile.depotOrigin;
    }

    boolean matches(MiningProfile profile) {
        if (mode == Mode.DEPOT && !origin(profile).equals(depot)) return false;
        return home.equals(profile.homePosition)
                && (mode != Mode.MINE
                        || targets.equals(profile.oreTargets)
                                && Objects.equals(harvestMode, profile.harvestMode)
                                && minY == profile.minY
                                && maxY == profile.maxY);
    }

    Mode stage(long now, boolean audited) {
        if (notBefore > now) return Mode.WAIT;
        if (countStock && !audited) return Mode.AUDIT;
        return mode;
    }
}

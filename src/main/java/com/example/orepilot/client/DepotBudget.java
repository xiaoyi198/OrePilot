package com.example.orepilot.client;

import java.util.*;
import java.util.function.Function;

/** Allocate current and queued work before pricing the next construction phase. */
final class DepotBudget {
    static Map<String, Integer> available(
            Map<String, Integer> stock,
            MaterialOrder active,
            FieldTask field,
            List<QueuedJob> jobs,
            Function<Map<String, Integer>, MaterialPlanner.Catalog> catalog) {
        var left = new TreeMap<>(stock);
        var held = new LinkedHashMap<String, Integer>();
        if (active != null) {
            held.putAll(active.reserved);
            active.required.forEach((key, n) -> held.merge(key, n, Math::max));
            active.supplies.forEach((key, n) -> held.merge(key, n, Integer::sum));
        }
        if (field != null) reserveField(held, field.spec, field.cursor, 1);
        var goals = new LinkedHashMap<String, Integer>();
        for (var job : jobs) {
            if (job.field() != null) reserveField(held, job.field(), 0, job.repeats());
            job.goals()
                    .forEach(
                            (key, n) -> {
                                long count = (long) n * job.repeats() + goals.getOrDefault(key, 0);
                                if (count > 1_000_000L) throw new MaterialPlanner.Limit();
                                goals.put(key, (int) count);
                            });
        }
        subtract(left, held);
        if (!goals.isEmpty()) {
            var budget = new MaterialPlanner(catalog.apply(left)).plan(goals, left);
            subtract(left, budget.used());
            subtract(left, budget.supplies());
        }
        return left;
    }

    private static void reserveField(
            Map<String, Integer> totals, FieldSpec work, int done, int times) {
        int remaining = Math.max(0, work.cells() - done);
        int n =
                switch (work.kind()) {
                    case ROAD -> remaining;
                    case FILL -> remaining * 4;
                    case BREED -> work.amount() * 2;
                    default -> 0;
                };
        if (n > 0 && work.item() != null && !work.item().isBlank())
            totals.merge(work.item(), n * times, Integer::sum);
    }

    private static void subtract(Map<String, Integer> free, Map<String, Integer> used) {
        used.forEach(
                (key, n) -> free.computeIfPresent(key, (k, value) -> value > n ? value - n : null));
    }

    private DepotBudget() {}
}

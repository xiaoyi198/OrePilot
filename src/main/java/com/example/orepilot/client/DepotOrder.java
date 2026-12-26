package com.example.orepilot.client;

import com.example.orepilot.client.DepotState.Stack;

import java.util.*;

/** The physical slot sequence of a standard storage menu. Null is an empty slot. */
final class DepotOrder {
    record Switch(int source, int target) {}

    static List<Switch> arrange(List<Stack> original) {
        var totals = new HashMap<String, Long>();
        for (var stack : original)
            if (stack != null) totals.merge(stack.id(), (long) stack.count(), Long::sum);
        var byType =
                Comparator.<Stack>comparingLong(s -> totals.get(s.id()))
                        .reversed()
                        .thenComparing(Stack::id)
                        .thenComparing(Stack::variant)
                        .thenComparing(Comparator.comparingInt(Stack::count).reversed());
        var expected = new ArrayList<>(original);
        expected.sort(Comparator.nullsLast(byType));
        if (expected.equals(original)) return List.of();

        var slots = new ArrayList<>(original);
        var result = new ArrayList<Switch>();
        for (int i = 0; i < slots.size(); i++) {
            Stack wanted = expected.get(i), current = slots.get(i);
            if (wanted == null) break;
            if (wanted.equals(current)) continue;
            // For duplicate stacks, resolve both positions at once when possible.
            int candidate = -1;
            for (int j = i + 1; j < slots.size(); j++) {
                if (!wanted.equals(slots.get(j)) || wanted.equals(expected.get(j))) continue;
                candidate = j;
                if (Objects.equals(current, expected.get(j))) break;
            }
            if (candidate < 0) throw new IllegalStateException("Lost shelf stack during ordering");
            result.add(new Switch(candidate, i));
            Collections.swap(slots, candidate, i);
        }
        return result;
    }

    private DepotOrder() {}
}

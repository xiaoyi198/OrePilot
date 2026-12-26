package com.example.orepilot.client;

import java.util.Comparator;
import java.util.stream.IntStream;

/** A recent exact withdrawal records the personal count in each slot, including the hotbar. */
record DepotReceipt(String id, int[] before) {
    DepotReceipt {
        before = before.clone();
    }

    @Override
    public int[] before() {
        return before.clone();
    }

    static int[] protect(String item, int keep, int[] held, DepotReceipt prior) {
        int[] floor = new int[held.length];
        if (prior != null && item.equals(prior.id)) {
            for (int i = 0; i < Math.min(floor.length, prior.before.length) && keep > 0; i++) {
                floor[i] = Math.min(keep, Math.min(held[i], prior.before[i]));
                keep -= floor[i];
            }
        }
        if (keep > 0) {
            // Keep quick-access stacks and small remainders before breaking up a full stack.
            var slots =
                    IntStream.range(0, held.length)
                            .boxed()
                            .sorted(
                                    Comparator.comparingInt((Integer i) -> i < 9 ? 0 : 1)
                                            .thenComparingInt(i -> held[i]))
                            .toList();
            for (int i : slots) {
                int n = Math.min(held[i] - floor[i], keep);
                floor[i] += n;
                keep -= n;
                if (keep == 0) break;
            }
        }
        return floor;
    }
}

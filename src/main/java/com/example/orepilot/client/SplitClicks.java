package com.example.orepilot.client;

import java.util.Arrays;

/** Shortest legal left/right click sequence for an exact split between two compatible slots. */
final class SplitClicks {
    static final int SOURCE_LEFT = 0, SOURCE_RIGHT = 1, TARGET_LEFT = 2, TARGET_RIGHT = 3;
    private static final int[] WHOLE = {SOURCE_LEFT, TARGET_LEFT};
    private static final int[] TOP_UP = {SOURCE_LEFT, TARGET_LEFT, SOURCE_LEFT};

    static int[] plan(int from, int to, int fromMax, int toMax, int count, boolean reversible) {
        if (count < 1 || count > from || count > toMax - to) throw new IllegalArgumentException();
        if (count == from) return WHOLE;
        if (count == toMax - to) return TOP_UP;
        // Furnace inputs and outputs may not support reverse pickup or reinsertion.
        if (!reversible || from > fromMax || fromMax > 64 || toMax > 64) {
            int[] path = new int[count + 2];
            Arrays.fill(path, 1, count + 1, TARGET_RIGHT);
            return path;
        }
        if (count == (from + 1) / 2) return new int[] {SOURCE_RIGHT, TARGET_LEFT};
        int stride = toMax + 1, total = from + to, size = (fromMax + 1) * stride;
        int start = from * stride + to, end = (from - count) * stride + to + count;
        int[] queue = new int[size], prev = new int[size];
        byte[] action = new byte[size];
        queue[0] = start;
        prev[start] = -1;
        int front = 0, back = 1;
        while (front < back && prev[end] == 0) {
            int state = queue[front++];
            int a = state / stride, b = state % stride, carried = total - a - b;
            for (int step = 0; step < 4; step++) {
                boolean source = step < 2, right = (step & 1) != 0;
                int n = source ? a : b, max = source ? fromMax : toMax;
                int delta =
                        carried == 0
                                ? -(right ? (n + 1) / 2 : n)
                                : Math.min(max - n, right ? 1 : carried);
                if (delta == 0) continue;
                int next = state + delta * (source ? stride : 1);
                if (prev[next] != 0) continue;
                prev[next] = state + 1;
                action[next] = (byte) step;
                queue[back++] = next;
            }
        }
        if (prev[end] == 0) throw new IllegalStateException("Unreachable split");
        int len = 0;
        for (int k = end; k != start; k = prev[k] - 1) len++;
        int[] result = new int[len];
        for (int k = end; k != start; k = prev[k] - 1) result[--len] = action[k];
        return result;
    }

    private SplitClicks() {}
}

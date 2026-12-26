package com.example.orepilot.client;

import static org.junit.Assert.*;

import org.junit.Test;

public class HaulJobTest {
    @Test
    public void partialTransferNeverExceedsRequestedCount() {
        for (int n = 1; n <= 64; n++)
            for (int capacity = 0; capacity <= 64; capacity++)
                for (int remaining = 1; remaining <= 100; remaining++) {
                    int move = ContainerTransfer.transferSize(n, capacity, remaining);
                    assertTrue(move >= 0 && move <= remaining && move <= capacity && move <= n);
                    assertEquals(capacity == 0, move == 0);
                    assertEquals(Math.min(remaining, Math.min(n, capacity)), move);
                }
    }
}

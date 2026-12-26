package com.example.orepilot.client;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class DepotReceiptTest {
    @Test
    public void preservePersonalSlotsAfterPickupEvenWithNoEmptyBackpack() {
        int[] old = new int[36];
        old[8] = 17;
        old[20] = 5;
        var receipt = new DepotReceipt("a", old);
        int[] full = new int[36];
        Arrays.fill(full, 64);
        assertArrayEquals(old, DepotReceipt.protect("a", 22, full, receipt));
        int[] copy = receipt.before();
        copy[8] = 0;
        assertArrayEquals(old, receipt.before());
        for (int n = 0; n <= 64 * 36; n += 7) {
            int[] keep = DepotReceipt.protect("a", n, full, receipt);
            assertEquals(n, Arrays.stream(keep).sum());
            for (int kept : keep) assertTrue(kept >= 0 && kept <= 64);
        }
    }

    @Test
    public void otherItemsCannotReserveEmptySlots() {
        var held = new int[] {0, 15, 59};
        var previous = new DepotReceipt("b", new int[] {12, 0, 8});
        assertArrayEquals(new int[] {0, 14, 0}, DepotReceipt.protect("a", 14, held, previous));
        assertArrayEquals(new int[] {0, 6, 8}, DepotReceipt.protect("b", 14, held, previous));
    }
}

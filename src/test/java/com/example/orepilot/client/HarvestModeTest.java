package com.example.orepilot.client;

import static com.example.orepilot.client.HarvestMode.*;

import static org.junit.Assert.*;

import org.junit.Test;

public class HarvestModeTest {
    private final Tool silk = new Tool(1, 1, 0, 9f, 66, true);
    private final Tool fortune = new Tool(2, 0, 3, 7f, 50, false);
    private final Tool bare = new Tool(3, 0, 0, 9f, 88, false);

    @Test
    public void strictSilkRequiresARealEnchantment() {
        assertNull(SILK.better(null, fortune));
        assertSame(silk, SILK.better(null, silk));
    }

    @Test
    public void rawOresDoNotBecomeSilkBlocks() {
        assertNull(DROPS.better(null, silk));
        assertSame(fortune, DROPS.better(bare, fortune));
        assertSame(bare, DROPS.better(bare, new Tool(4, 0, 3, 10f, 3, true)));
    }

    @Test
    public void keepsSelectedWhenEquivalent() {
        var same = new Tool(4, 0, 0, 9f, 80, true);
        assertSame(same, AUTO.better(bare, same));
        assertSame(bare, PLAIN.better(bare, silk));
    }
}

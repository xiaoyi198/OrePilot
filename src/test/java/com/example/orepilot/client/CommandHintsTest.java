package com.example.orepilot.client;

import static com.example.orepilot.client.CommandHints.*;

import static org.junit.Assert.*;

import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import org.junit.Test;

public class CommandHintsTest {
    @Test
    public void preserveTimingAndEarlierMaterials() {
        String raw = "21:30 stored minecraft:coal * 3,   #forge:or";
        var request = JOB.parse(raw);
        assertEquals(MATERIAL, request.kind());
        assertEquals("#forge:or", raw.substring(request.start()));
        raw = "+7 work road 12 1 cob";
        assertEquals("cob", raw.substring(JOB.parse(raw).start()));
        assertEquals(ITEM_ID, JOB.parse(raw).kind());
        assertEquals(SHELF, DEPOT.parse("zone #forge:ingots r1-").kind());
        assertEquals(EXTERNAL, DEPOT.parse("unregister S-").kind());
        assertTrue(DEPOT.parse("expand ").names().contains("left"));
        assertTrue(ITEM.parse("minecraft:moss_block 2 ").names().contains("plot"));
        assertTrue(JOB.parse("+10 ").names().contains("sort"));
        assertEquals(0, PROFILE.parse("My Mining Profile").start());
    }

    @Test
    public void brigadierReplacesOnlyTheActiveWord() {
        String prefix = "orepilot depot ";
        String cmd = prefix + "expand le";
        var result = DEPOT.complete(new SuggestionsBuilder(cmd, prefix.length())).join().getList();
        assertEquals(1, result.size());
        assertEquals(prefix + "expand left", result.get(0).apply(cmd));
        assertTrue(CommandHints.matches("minecraft:iron_ore", "iron"));
        assertTrue(CommandHints.matches("R1-01-R2", "r1-"));
        assertFalse(CommandHints.matches("mod:ore", "minecraft:ore"));
    }
}

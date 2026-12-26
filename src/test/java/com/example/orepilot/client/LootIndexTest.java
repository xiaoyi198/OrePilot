package com.example.orepilot.client;

import static org.junit.Assert.*;

import com.google.gson.JsonParser;

import org.junit.Test;

public class LootIndexTest {
    @Test
    public void preservesConditionalAlternativeToolsAndSources() {
        var index = new LootIndex();
        index.read(
                "blocks/sample",
                JsonParser.parseString(
                                """
{"pools":[{"entries":[{"type":"minecraft:alternatives","children":[
  {"type":"minecraft:item","name":"minecraft:ore","conditions":[{"enchantment":"minecraft:silk_touch"}]},
  {"type":"minecraft:item","name":"minecraft:gem","functions":[{"enchantment":"minecraft:fortune"}]}]}]}]}
""")
                        .getAsJsonObject());
        assertTrue(index.sources("minecraft:ore").get(0).silk());
        assertFalse(index.sources("minecraft:gem").get(0).silk());
        assertTrue(index.boosts("minecraft:sample"));
        assertEquals(2, index.items());
    }
}

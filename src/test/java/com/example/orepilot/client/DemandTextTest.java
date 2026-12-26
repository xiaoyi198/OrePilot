package com.example.orepilot.client;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;
import java.util.function.Function;

public class DemandTextTest {
    @Test
    public void noisyLabelsTagsAndCounts() {
        var result =
                DemandText.parse(
                        "2 x <item:create:brass_ingot>\r\ncreate:brass_ingot * 3，§a橡木 × 1;"
                                + " <tag:items:forge:ores/iron> 8; 2 #forge:ores/iron",
                        s -> s.equals("橡木") ? "minecraft:oak_log" : s);
        assertEquals(
                Map.of("create:brass_ingot", 5, "minecraft:oak_log", 1, "#forge:ores/iron", 10),
                result);
    }

    @Test
    public void wholePasteIsRejectedIfAnyEntryIsAmbiguous() {
        for (String value :
                List.of(
                        "",
                        "/give @s minecraft:stone",
                        "minecraft:stone 0",
                        "minecraft:stone*900000",
                        "minecraft:air",
                        "foo:../../escape",
                        "minecraft:stone{Count:4}",
                        "one:two*65536,one:two",
                        "not_a_key",
                        "untrusted data",
                        "a:a;".repeat(65))) {
            assertThrows(
                    value,
                    DemandText.Invalid.class,
                    () -> DemandText.parse(value, Function.identity()));
        }
    }

    @Test
    public void numericItemPathsAreNotCounts() {
        assertEquals(
                Map.of("x:thing_x32", 1, "x:thing2", 32),
                DemandText.parse("x:thing_x32\nx:thing2 x32", s -> s));
    }

    @Test
    public void typedBatchesAreParsedAsAnOrderNotASearch() {
        assertTrue(DemandText.hasQuantityOrList("#forge:ores/iron * 5"));
        assertTrue(DemandText.hasQuantityOrList("钻石，苔藓块"));
        assertTrue(DemandText.hasQuantityOrList("2x minecraft:apple"));
        assertTrue(DemandText.hasQuantityOrList("minecraft:clay 5"));
        assertFalse(DemandText.hasQuantityOrList("minecraft:music_disc_13"));
        assertFalse(DemandText.hasQuantityOrList("red bed"));
    }
}

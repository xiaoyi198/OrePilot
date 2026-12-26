package com.example.orepilot.client;

import static com.example.orepilot.client.Acquisition.*;
import static com.example.orepilot.client.MaterialPlanner.*;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class AcquisitionTest {
    @Test
    public void operationInputsAreSeparateFromRecipeConsumption() {
        assertEquals("minecraft:blue_concrete_powder", CONVERT.consumes("minecraft:blue_concrete"));
        assertEquals("minecraft:warped_stem", CONVERT.consumes("minecraft:stripped_warped_stem"));
        assertEquals("minecraft:pumpkin", CONVERT.consumes("minecraft:carved_pumpkin"));
        assertEquals("minecraft:glass_bottle", HIVE.consumes("minecraft:honey_bottle"));
        assertNull(HIVE.consumes("minecraft:honeycomb"));
        assertEquals(MINE, Acquisition.method("example:red_wool"));
        assertEquals(MINE, Acquisition.method("minecraft:blue_concrete_powder"));
        assertEquals(TIMBER, Acquisition.method("minecraft:oak_log"));
        assertEquals(FARM, Acquisition.method("minecraft:cocoa_beans"));
        assertEquals(List.of("minecraft:beetroots"), FARM.targets("minecraft:beetroot_seeds"));
    }

    @Test
    public void reserveEmptyBucketsAndGroupLocalInteractionsBeforeOre() {
        var p =
                new MaterialPlanner(
                        new Catalog() {
                            public Source source(String id) {
                                var op = Acquisition.method(id);
                                return new Source(
                                        op == MINE ? List.of("minecraft:iron_ore") : op.targets(id),
                                        HarvestMode.AUTO,
                                        op);
                            }

                            public List<Recipe> recipes(String id) {
                                return List.of();
                            }
                        });
        var wants = new LinkedHashMap<String, Integer>();
        wants.put("minecraft:raw_iron", 5);
        wants.put("minecraft:milk_bucket", 3);
        wants.put("minecraft:water_bucket", 1);
        var plan = p.plan(wants, Map.of("minecraft:milk_bucket", 1));
        assertEquals(Map.of("minecraft:bucket", 3), plan.supplies());
        var order = new MaterialOrder(plan);
        assertEquals("minecraft:milk_bucket", order.next(Map.of("minecraft:milk_bucket", 1)));
        assertEquals(List.of("minecraft:iron_ore"), order.targets());
    }

    @Test
    public void prefersExistingWoolAndDyeWhenNoSheepAreNeeded() {
        var p =
                new MaterialPlanner(
                        new Catalog() {
                            public Source source(String id) {
                                return new Source(List.of(), HarvestMode.AUTO, SHEAR);
                            }

                            public List<Recipe> recipes(String id) {
                                return List.of(
                                        new Recipe(
                                                "dye",
                                                1,
                                                List.of(List.of("white"), List.of("blue_dye")),
                                                false));
                            }
                        });
        var ready = p.plan(Map.of("blue", 1), Map.of("blue_dye", 1, "white", 1));
        assertTrue(ready.complete());
        assertEquals(Map.of("dye", 1), ready.crafts());
        var oneMissing = p.plan(Map.of("blue", 1), Map.of("blue_dye", 1));
        assertEquals(Map.of("blue", 1), oneMissing.gather());
        assertTrue(oneMissing.used().isEmpty());
    }
}

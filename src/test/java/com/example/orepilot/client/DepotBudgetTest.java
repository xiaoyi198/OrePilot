package com.example.orepilot.client;

import static com.example.orepilot.client.RunPlan.Mode;

import static org.junit.Assert.*;

import com.example.orepilot.client.TunnelPlanner.Point;
import com.example.orepilot.config.MiningProfile;

import org.junit.Test;

import java.util.*;

public class DepotBudgetTest {
    @Test
    public void shareOnlyTheSurplusOfRoadAndCraftingMaterials() {
        var p = new MiningProfile("minecraft:overworld");
        var recipe = QueuedJob.draft(p, Mode.ORDER, null, Map.of("minecraft:chest", 2), true, null);
        var road =
                new FieldSpec(
                        FieldSpec.Kind.ROAD,
                        new Point(0, 63, 0),
                        0,
                        -1,
                        24,
                        1,
                        "minecraft:stone",
                        null,
                        null,
                        true);
        var queued = QueuedJob.draft(p, Mode.FIELD, road, Map.of(), false, null);
        var physical =
                Map.of("minecraft:stone", 100, "minecraft:oak_planks", 26, "minecraft:chest", 1);
        var free = DepotPalette.usable(physical, Map.of("minecraft:stone", 10), Set.of());
        var remaining =
                DepotBudget.available(
                        free,
                        null,
                        null,
                        List.of(recipe, queued),
                        ignored ->
                                new MaterialPlanner.Catalog() {
                                    public MaterialPlanner.Source source(String s) {
                                        return null;
                                    }

                                    public List<MaterialPlanner.Recipe> recipes(String id) {
                                        if (!id.equals("minecraft:chest")) return List.of();
                                        return List.of(
                                                new MaterialPlanner.Recipe(
                                                        id,
                                                        1,
                                                        Collections.nCopies(
                                                                8, List.of("minecraft:oak_planks")),
                                                        false));
                                    }
                                });
        assertEquals(Map.of("minecraft:stone", 66, "minecraft:oak_planks", 18), remaining);
        assertEquals(90, (int) free.get("minecraft:stone"));
    }

    @Test
    public void noRecipeScanForActiveConstructionOrAPlainMine() {
        var field =
                new FieldTask(
                        new FieldSpec(
                                FieldSpec.Kind.FILL,
                                new Point(0, 63, 0),
                                1,
                                0,
                                3,
                                1,
                                "minecraft:dirt",
                                null,
                                null,
                                true));
        field.cursor = 7;
        var remaining =
                DepotBudget.available(
                        Map.of("minecraft:dirt", 27),
                        null,
                        field,
                        List.of(),
                        ignored -> {
                            throw new AssertionError();
                        });
        assertEquals(Map.of("minecraft:dirt", 19), remaining);
    }
}

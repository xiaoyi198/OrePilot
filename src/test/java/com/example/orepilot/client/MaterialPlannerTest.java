package com.example.orepilot.client;

import static com.example.orepilot.client.MaterialPlanner.*;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.*;

public class MaterialPlannerTest {
    private final Map<String, List<Recipe>> recipes = new LinkedHashMap<>();
    private final Map<String, Source> raw = new HashMap<>();
    private final MaterialPlanner planner =
            new MaterialPlanner(
                    new Catalog() {
                        public boolean hasManualSource(String item) {
                            return item.equals("leather") || item.equals("cream");
                        }

                        public String machine(String id) {
                            return id.startsWith("roller") ? "example:roller" : "";
                        }

                        public Source source(String item) {
                            return raw.get(item);
                        }

                        public List<Recipe> recipes(String item) {
                            return recipes.getOrDefault(item, List.of());
                        }
                    });

    private void raw(String... ids) {
        for (String id : ids) raw.put(id, new Source(List.of(id + "_ore"), HarvestMode.DROPS));
    }

    private void recipe(String product, int count, String... slots) {
        var choices = Arrays.stream(slots).map(s -> List.of(s.split("/"))).toList();
        recipes.computeIfAbsent(product, k -> new ArrayList<>())
                .add(new Recipe(product, count, choices, product.equals("iron")));
    }

    @Test
    public void prioritizesIngotSmeltingOverCompressionCyclesAndSharesStock() {
        raw("ore", "log");
        recipe("iron", 9, "iron_block");
        recipe("iron_block", 1, Collections.nCopies(9, "iron").toArray(new String[0]));
        recipe("iron", 1, "ore");
        recipe("planks", 4, "log");
        recipe("chest", 1, Collections.nCopies(8, "planks").toArray(new String[0]));
        recipe("hopper", 1, "iron", "iron", "iron", "iron", "iron", "chest");
        Result plan = planner.plan(Map.of("hopper", 2), Map.of("iron", 2, "chest", 1, "log", 1));
        assertEquals(Map.of("ore", 8, "log", 1), plan.gather());
        assertEquals(8, plan.smelts());
        assertEquals(Map.of("iron", 2, "chest", 1, "log", 1), plan.used());
        assertTrue(plan.manual().isEmpty());
    }

    @Test
    public void combinesVariantsAndReusesRoundedRemainders() {
        raw("log", "coal");
        recipe("planks", 4, "log");
        recipe("stick", 4, "planks", "planks");
        recipe("torch", 4, "coal", "stick");
        recipe("ladder", 1, "stick", "stick", "stick");
        recipe("panel", 1, "a/b", "a/b");
        Result plan =
                planner.plan(Map.of("ladder", 1, "torch", 4, "panel", 1), Map.of("a", 1, "b", 1));
        assertEquals(Map.of("coal", 1, "log", 1), plan.gather());
        assertTrue(plan.manual().isEmpty());
        assertEquals(1, (int) plan.crafts().get("stick"));
    }

    @Test
    public void alternativesDoNotDoubleSpendAndUnknownsRemainManual() {
        raw("ore");
        recipe("part", 1, "rare", "missing");
        recipe("part", 1, "rare", "ore");
        Result plan = planner.plan(Map.of("part", 1, "mystery", 5), Map.of("rare", 1));
        assertEquals(Map.of("rare", 1), plan.used());
        assertEquals(Map.of("mystery", 5), plan.manual());
        assertEquals(Map.of("ore", 1), plan.gather());
    }

    @Test
    public void unpackStoredCoalBeforeMiningTheRemainder() {
        raw("coal");
        recipe("coal", 9, "coal_block");
        recipe("coal_block", 1, Collections.nCopies(9, "coal").toArray(new String[0]));
        Result plan = planner.plan(Map.of("coal", 12), Map.of("coal_block", 1, "coal", 1));
        assertEquals(Map.of("coal", 2), plan.gather());
        assertEquals(1, (int) plan.crafts().get("coal"));
    }

    @Test
    public void directDropBeatsFourMissingHidesButUsesOwnedSets() {
        recipe("leather", 1, "hide", "hide", "hide", "hide");
        recipe("book", 1, "leather", "paper", "paper", "paper");
        raw("paper");
        var plan = planner.plan(Map.of("book", 1), Map.of());
        assertEquals(Map.of("leather", 1), plan.manual());
        assertEquals(Map.of("paper", 3), plan.gather());
        assertFalse(plan.crafts().containsKey("leather"));
        assertTrue(planner.plan(Map.of("leather", 1), Map.of("hide", 4)).complete());
        var mixed = planner.plan(Map.of("leather", 5), Map.of("leather", 1, "hide", 10));
        assertEquals(Map.of("leather", 1, "hide", 8), mixed.used());
        assertEquals(Map.of("leather", 2), mixed.crafts());
        assertEquals(Map.of("leather", 2), mixed.manual());
    }

    @Test
    public void directDropAllowsCheaperModRecipeAndPartialMultiInputCrafts() {
        recipe("cream", 1, "powder", "slime");
        var plan = planner.plan(Map.of("cream", 4), Map.of("powder", 2, "slime", 1));
        assertEquals(Map.of("cream", 3), plan.manual());
        assertEquals(Map.of("slime", 1, "powder", 1), plan.used());
        raw("resin");
        recipe("cream", 3, "resin");
        plan = planner.plan(Map.of("cream", 4), Map.of("powder", 2, "slime", 1));
        assertTrue(plan.manual().isEmpty());
        assertTrue(plan.used().isEmpty());
        assertEquals(Map.of("resin", 2), plan.gather());
    }

    @Test
    public void interchangeableWoodsShareOneSourceUnlessTheOtherIsAlreadyOwned() {
        raw("oak", "acacia");
        recipe("oak_planks", 4, "oak");
        recipe("acacia_planks", 4, "acacia");
        recipe("acacia_slab", 6, "acacia_planks", "acacia_planks", "acacia_planks");
        recipe("oak_slab", 6, "oak_planks", "oak_planks", "oak_planks");
        recipe(
                "cabinet",
                1,
                "oak_planks",
                "oak_planks",
                "oak_planks",
                "oak_planks",
                "acacia_slab/oak_slab",
                "acacia/oak");
        var planned = planner.plan(Map.of("cabinet", 1), Map.of());
        assertEquals(Map.of("oak", 3), planned.gather());
        assertTrue(planned.crafts().containsKey("oak_slab"));
        var stocked = planner.plan(Map.of("cabinet", 1), Map.of("acacia_slab", 2, "acacia", 1));
        assertEquals(Map.of("oak", 1), stocked.gather());
        assertEquals(Map.of("acacia_slab", 1, "acacia", 1), stocked.used());
    }

    @Test
    public void cyclicOnlyDoesNotBecomeFree() {
        recipe("nugget", 9, "ingot");
        recipe("ingot", 1, Collections.nCopies(9, "nugget").toArray(new String[0]));
        assertFalse(planner.plan(Map.of("ingot", 1), Map.of()).manual().isEmpty());
        assertTrue(planner.plan(Map.of("ingot", 1), Map.of("nugget", 9)).complete());
    }

    @Test
    public void templateCopyNeedsOneOriginalAndSevenDiamondsPerNewCopy() {
        String upgrade = "upgrade_smithing_template";
        raw("diamond", "rock");
        recipe(
                upgrade, 2, upgrade, "diamond", "diamond", "diamond", "diamond", "diamond",
                "diamond", "diamond", "rock");
        var first = planner.plan(Map.of(upgrade, 1), Map.of());
        assertEquals(Map.of(upgrade, 1), first.manual());
        assertTrue(first.gather().isEmpty());
        var copies = planner.plan(Map.of(upgrade, 3), Map.of(upgrade, 1));
        assertTrue(copies.manual().isEmpty());
        assertEquals(Map.of("diamond", 14, "rock", 2), copies.gather());
        assertEquals(Map.of(upgrade, 1), planner.plan(Map.of(upgrade, 2), Map.of()).manual());
    }

    @Test(expected = Limit.class)
    public void largeBranchIsBounded() {
        recipe("bundle", 1, "ore", "ore");
        raw("ore");
        planner.plan(Map.of("bundle", 1_000_000), Map.of());
    }

    @Test
    public void machineEstimatesCarryWarningsOnlyForTheSelectedRoute() {
        raw("raw_tin", "raw_iron");
        recipe("iron", 1, "raw_iron");
        recipe("part", 2, "raw_tin", "iron", "iron");
        recipe("roller_press", 3, "part");
        var result = planner.plan(Map.of("roller_press", 4), Map.of());
        assertEquals(Map.of("raw_tin", 1, "raw_iron", 2), result.gather());
        assertEquals(Map.of("roller_press", "example:roller"), result.machines());
        assertEquals(2, result.smelts());
        assertEquals(2, result.crafts().get("roller_press").intValue());
        recipes.get("roller_press")
                .add(new Recipe("manual_press", 3, List.of(List.of("part")), false));
        assertTrue(planner.plan(Map.of("roller_press", 4), Map.of()).machines().isEmpty());
    }
}

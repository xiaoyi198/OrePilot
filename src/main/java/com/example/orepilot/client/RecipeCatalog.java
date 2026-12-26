package com.example.orepilot.client;

import com.example.orepilot.OrePilot;
import com.example.orepilot.client.MaterialPlanner.Source;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SmithingTransformRecipe;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/**
 * A read-only snapshot of synchronized crafting and furnace recipes. Never asks a server for loot
 * tables.
 */
final class RecipeCatalog implements MaterialPlanner.Catalog {
    private final Map<String, List<Recipe<?>>> outputs = new LinkedHashMap<>();
    private final Map<String, List<MaterialPlanner.Recipe>> cache = new HashMap<>();
    private final Map<String, String> machines = new HashMap<>();
    private final Set<String> localWool = new HashSet<>();
    private final Map<String, Source> sources = new HashMap<>();
    private final Map<String, Integer> inventory;
    private final Set<String> localWood = new HashSet<>();
    private final Minecraft mc;
    private final boolean silkAvailable;
    private boolean ripeWheat, localStew;
    private final Set<String> localPlants = new HashSet<>();
    private static final Map<String, String> ORES =
            Map.ofEntries(
                    Map.entry("coal", "coal"),
                    Map.entry("raw_iron", "iron"),
                    Map.entry("raw_copper", "copper"),
                    Map.entry("raw_gold", "gold"),
                    Map.entry("diamond", "diamond"),
                    Map.entry("redstone", "redstone"),
                    Map.entry("lapis_lazuli", "lapis"),
                    Map.entry("emerald", "emerald"),
                    Map.entry("quartz", "quartz"));

    RecipeCatalog(Minecraft mc, Map<String, Integer> inventory) {
        this.mc = mc;
        silkAvailable =
                mc.player.getInventory().items.stream().anyMatch(s -> InventoryManager.silk(s) > 0);
        this.inventory = inventory;
        for (var r : mc.level.getRecipeManager().getRecipes()) {
            try {
                if (r.isSpecial()) continue;
                var type = r.getType();
                boolean machine =
                        type != RecipeType.CRAFTING
                                && type != RecipeType.SMELTING
                                && type != RecipeType.BLASTING
                                && type != RecipeType.STONECUTTING
                                && !(r instanceof SmithingTransformRecipe);
                var key = machine ? ForgeRegistries.RECIPE_TYPES.getKey(type) : null;
                if (machine && (key == null || key.getNamespace().equals("minecraft"))) continue;
                var out = r.getResultItem(mc.level.registryAccess());
                if (!basic(out)) continue;
                if (machine) machines.put(r.getId().toString(), key.toString());
                outputs.computeIfAbsent(id(out), k -> new ArrayList<>()).add(r);
            } catch (RuntimeException invalid) {
                OrePilot.LOGGER.debug("Unsupported dynamic recipe {}", r.getId(), invalid);
            }
        }
        // When several plank types work, prefer locally available wood.
        BlockPos here = mc.player.blockPosition();
        localStew =
                !mc.level
                        .getEntitiesOfClass(
                                net.minecraft.world.entity.animal.MushroomCow.class,
                                mc.player.getBoundingBox().inflate(20, 5, 20),
                                cow -> cow.isAlive() && !cow.isBaby())
                        .isEmpty();
        for (var sheep :
                mc.level.getEntitiesOfClass(
                        net.minecraft.world.entity.animal.Sheep.class,
                        mc.player.getBoundingBox().inflate(20, 5, 20),
                        s -> s.isAlive() && !s.isBaby() && !s.isSheared())) {
            localWool.add("minecraft:" + sheep.getColor().getName() + "_wool");
        }
        for (BlockPos p :
                BlockPos.betweenClosed(here.offset(-18, -3, -18), here.offset(18, 5, 18))) {
            if (!mc.level.hasChunkAt(p)) continue;
            var state = mc.level.getBlockState(p);
            if (state.isAir()) continue;
            if (state.is(net.minecraft.world.level.block.Blocks.WHEAT)
                    && net.minecraft.world.level.block.Blocks.WHEAT
                            instanceof net.minecraft.world.level.block.CropBlock crop
                    && crop.isMaxAge(state)) ripeWheat = true;
            if (state.is(BlockTags.FLOWERS))
                localPlants.add(String.valueOf(ForgeRegistries.BLOCKS.getKey(state.getBlock())));
            if (state.is(BlockTags.LOGS)) {
                String id = String.valueOf(ForgeRegistries.BLOCKS.getKey(state.getBlock()));
                localWood.add(id);
                localWood.add(id.replaceFirst("_(log|stem)$", "_planks"));
            }
        }
    }

    static String id(ItemStack stack) {
        return String.valueOf(ForgeRegistries.ITEMS.getKey(stack.getItem()));
    }

    static boolean basic(ItemStack stack) {
        if (stack.isEmpty() || stack.isDamaged()) return false;
        var tag = stack.getTag();
        return tag == null
                || tag.isEmpty()
                || tag.size() == 1 && tag.contains("Damage", 99) && tag.getInt("Damage") == 0;
    }

    static Map<String, Integer> inventory(Minecraft mc) {
        Map<String, Integer> contents = new LinkedHashMap<>();
        for (var stack : mc.player.getInventory().items) {
            if (basic(stack)) contents.merge(id(stack), stack.getCount(), Integer::sum);
        }
        return contents;
    }

    @Override
    public Source source(String item) {
        if (!sources.containsKey(item)) sources.put(item, lookup(item));
        return sources.get(item);
    }

    private Source lookup(String item) {
        var key = Targets.id(item).orElse(null);
        if (key == null || !ForgeRegistries.ITEMS.containsKey(key)) return null;
        String path = key.getPath();
        if (key.getNamespace().equals("minecraft")) {
            Acquisition method = Acquisition.method(item);
            if (!method.digging()
                    && !(path.equals("wheat_seeds") && !ripeWheat)
                    && !(method == Acquisition.STEW && !localStew))
                return new Source(method.targets(item), HarvestMode.AUTO, method);
            if (path.equals("string")) return single("minecraft:cobweb", HarvestMode.BLADE);
            if (path.equals("cobweb")) return single("minecraft:cobweb", HarvestMode.SHEARS);
            String ore = ORES.get(path);
            if (ore != null) {
                if (ore.equals("quartz"))
                    return single("minecraft:nether_quartz_ore", HarvestMode.DROPS);
                return new Source(
                        List.of("minecraft:" + ore + "_ore", "minecraft:deepslate_" + ore + "_ore"),
                        HarvestMode.DROPS);
            }
            switch (path) {
                case "cobblestone":
                    return single("minecraft:stone", HarvestMode.DROPS);
                case "cobbled_deepslate":
                    return single("minecraft:deepslate", HarvestMode.DROPS);
                case "flint":
                    return single("minecraft:gravel", HarvestMode.DROPS);
                case "clay_ball":
                    return single("minecraft:clay", HarvestMode.DROPS);
                case "glowstone_dust":
                    return single("minecraft:glowstone", HarvestMode.DROPS);
            }
        }
        if (ForgeRegistries.ITEMS.getValue(key) instanceof BlockItem block) {
            if (block.getBlock().defaultBlockState().is(BlockTags.LOGS)
                    && !path.startsWith("stripped_")
                    && (path.endsWith("_log") || path.endsWith("_stem")))
                return single(
                        String.valueOf(ForgeRegistries.BLOCKS.getKey(block.getBlock())),
                        HarvestMode.AUTO);
            if (path.endsWith("_ore"))
                return single(
                        String.valueOf(ForgeRegistries.BLOCKS.getKey(block.getBlock())),
                        HarvestMode.SILK);
        }
        if (!key.getNamespace().equals("minecraft")) {
            // Forge pairs item and ore tags by material. This is a hypothesis, not a
            // promise of a particular drop. The session will verify actual inventory.
            var material = ForgeRegistries.ITEMS.getValue(key);
            for (var tag : material.builtInRegistryHolder().tags().toList()) {
                var loc = tag.location();
                if (!loc.getNamespace().equals("forge")
                        || !loc.getPath().matches("(raw_materials|gems|dusts)/[a-z0-9_./-]+"))
                    continue;
                var name =
                        ResourceLocation.tryParse(
                                "forge:ores/"
                                        + loc.getPath().substring(loc.getPath().indexOf('/') + 1));
                var blocks =
                        ForgeRegistries.BLOCKS
                                .tags()
                                .getTag(TagKey.create(Registries.BLOCK, name))
                                .stream()
                                .filter(b -> !b.defaultBlockState().hasBlockEntity())
                                .map(ForgeRegistries.BLOCKS::getKey)
                                .filter(Objects::nonNull)
                                .sorted(
                                        Comparator.comparing(
                                                        (ResourceLocation k) ->
                                                                !k.getNamespace()
                                                                        .equals(key.getNamespace()))
                                                .thenComparing(ResourceLocation::toString))
                                .limit(48)
                                .map(Object::toString)
                                .toList();
                if (!blocks.isEmpty())
                    return new Source(blocks, HarvestMode.DROPS, Acquisition.TAGGED);
            }
        }
        return VanillaSources.natural(item, silkAvailable);
    }

    private static Source single(String id, HarvestMode mode) {
        return new Source(List.of(id), mode);
    }

    private int priority(String item) {
        if (inventory.containsKey(item)) return 0;
        // The wooden_slabs tag may start with acacia even in a spruce forest.
        // Tie it to the same family as the planks and logs required by the rest of the recipe.
        String family =
                item.endsWith("_slab") ? item.substring(0, item.length() - 5) + "_planks" : item;
        if (family.endsWith("_planks")) {
            String wood = family.substring(0, family.length() - 7);
            if (inventory.containsKey(family)
                    || inventory.containsKey(wood + "_log")
                    || inventory.containsKey(wood + "_stem")) return 1;
        }
        if (localWood.contains(family) || localWool.contains(item) || localPlants.contains(item))
            return 2;
        if (item.equals("minecraft:sand")
                || item.equals("minecraft:cobblestone")
                || item.equals("minecraft:oak_log")
                || family.equals("minecraft:oak_planks")
                || item.equals("minecraft:white_wool")) return 3;
        var source = source(item);
        return source == null ? 5 : source.harvest() == HarvestMode.SILK ? 6 : 4;
    }

    @Override
    public boolean hasManualSource(String item) {
        // Common direct drops or hazardous blocks described in the vanilla guide.
        // We never hunt passive mobs or direct a miner onto magma for a material order.
        return switch (item) {
            case "minecraft:leather", "minecraft:magma_cream", "minecraft:magma_block" -> true;
            default -> false;
        };
    }

    @Override
    public String machine(String recipeId) {
        return machines.getOrDefault(recipeId, "");
    }

    @Override
    public List<MaterialPlanner.Recipe> recipes(String item) {
        return cache.computeIfAbsent(item, this::convert);
    }

    private boolean avoidRare(List<List<String>> slots, String id) {
        return !inventory.containsKey(id)
                && !localPlants.contains(id)
                && slots.stream().anyMatch(slot -> slot.equals(List.of(id)));
    }

    private static String colourFamily(String id) {
        if (!id.startsWith("minecraft:")) return null;
        for (String suffix :
                List.of("wool", "bed", "carpet", "banner", "stained_glass", "stained_glass_pane"))
            if (id.endsWith("_" + suffix)) return suffix;
        return null;
    }

    private List<MaterialPlanner.Recipe> convert(String item) {
        if (item.startsWith("#")) {
            var key =
                    Targets.id(item.substring(1))
                            .orElseThrow(() -> TaskFailure.pause("field_item"));
            var options =
                    ForgeRegistries.ITEMS
                            .tags()
                            .getTag(TagKey.create(Registries.ITEM, key))
                            .stream()
                            .filter(i -> i != net.minecraft.world.item.Items.AIR)
                            .map(ForgeRegistries.ITEMS::getKey)
                            .filter(Objects::nonNull)
                            .map(Object::toString)
                            .distinct()
                            .sorted(
                                    Comparator.<String>comparingInt(this::priority)
                                            .thenComparing(String::compareTo))
                            .toList();
            if (options.isEmpty()) throw TaskFailure.pause("field_item");
            return List.of(new MaterialPlanner.Recipe(item, 1, List.of(options), false));
        }
        List<MaterialPlanner.Recipe> recipes = new ArrayList<>();
        candidate:
        for (var r : outputs.getOrDefault(item, List.of())) {
            try {
                boolean machine = machines.containsKey(r.getId().toString());
                var result = r.getResultItem(mc.level.registryAccess());
                List<List<String>> slots = new ArrayList<>();
                if (r instanceof SmithingTransformRecipe smith) {
                    List<String> templates = new ArrayList<>(),
                            bases = new ArrayList<>(),
                            additions = new ArrayList<>();
                    for (var candidate : ForgeRegistries.ITEMS.getValues()) {
                        var test = new ItemStack(candidate);
                        if (test.isEmpty()) continue;
                        if (smith.isTemplateIngredient(test)) templates.add(id(test));
                        if (smith.isBaseIngredient(test)) bases.add(id(test));
                        if (smith.isAdditionIngredient(test)) additions.add(id(test));
                    }
                    slots.addAll(List.of(templates, bases, additions));
                }
                for (var ingredient : r.getIngredients()) {
                    if (ingredient.isEmpty()) continue;
                    var displayed = ingredient.getItems();
                    int amount = 1;
                    if (machine) {
                        // External machines are material estimates only. Unsupported
                        // NBT, alternative counts or partial lists are never guessed.
                        if (!ingredient.isSimple() || displayed.length == 0) continue candidate;
                        amount = displayed[0].getCount();
                        if (amount < 1 || slots.size() + amount > 64) continue candidate;
                        for (ItemStack stack : displayed)
                            if (!basic(stack) || stack.getCount() != amount) continue candidate;
                    }
                    var choices =
                            Arrays.stream(displayed)
                                    .filter(RecipeCatalog::basic)
                                    .map(RecipeCatalog::id)
                                    .distinct()
                                    .sorted(
                                            Comparator.<String>comparingInt(this::priority)
                                                    .thenComparing(String::compareTo))
                                    .toList();
                    String family = colourFamily(item);
                    if (family != null
                            && !choices.isEmpty()
                            && choices.stream().allMatch(i -> family.equals(colourFamily(i)))) {
                        // A dye recipe can accept 15 interchangeable colours, each with its
                        // own inverse recipe. Use owned colours first, then the neutral base.
                        choices =
                                choices.stream()
                                        .filter(
                                                i ->
                                                        inventory.containsKey(i)
                                                                || i.equals(
                                                                        "minecraft:white_"
                                                                                + family))
                                        .toList();
                    }
                    for (int i = 0; i < amount; i++) slots.add(choices);
                }
                String packed =
                        switch (item) {
                            case "minecraft:wheat" -> "minecraft:hay_block";
                            case "minecraft:slime_ball" -> "minecraft:slime_block";
                            case "minecraft:honey_bottle" -> "minecraft:honey_block";
                            case "minecraft:dried_kelp" -> "minecraft:dried_kelp_block";
                            default -> "";
                        };
                if (!packed.isEmpty()
                        && !inventory.containsKey(packed)
                        && slots.stream().anyMatch(slot -> slot.contains(packed))) continue;
                // A legal conversion may involve a boss or a sniffer. Do not prefer
                // it to ordinary pigments solely because a flower breaks in one click.
                if (item.equals("minecraft:black_dye") && avoidRare(slots, "minecraft:wither_rose")
                        || item.equals("minecraft:cyan_dye")
                                && avoidRare(slots, "minecraft:pitcher_plant")) continue;
                if (!slots.isEmpty()
                        && slots.size() <= (machine ? 64 : 9)
                        && slots.stream().noneMatch(List::isEmpty))
                    recipes.add(
                            new MaterialPlanner.Recipe(
                                    r.getId().toString(),
                                    result.getCount(),
                                    slots,
                                    r.getType() == RecipeType.SMELTING
                                            || r.getType() == RecipeType.BLASTING));
            } catch (RuntimeException invalid) {
                OrePilot.LOGGER.debug("Unsupported ingredient in {}", r.getId(), invalid);
            }
        }
        recipes.sort(
                Comparator.<MaterialPlanner.Recipe>comparingInt(
                                r -> machines.containsKey(r.id()) ? 1 : 0)
                        .thenComparingInt(
                                r ->
                                        r.inputs().stream()
                                                .mapToInt(slot -> priority(slot.get(0)))
                                                .min()
                                                .orElse(9))
                        .thenComparing(MaterialPlanner.Recipe::id));
        return List.copyOf(recipes);
    }
}

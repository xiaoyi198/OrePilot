package com.example.orepilot.client;

import com.example.orepilot.client.MaterialPlanner.Source;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.Set;

/**
 * Keep the set of automatic targets narrow. A loot-table entry alone is not permission to dismantle
 * a build.
 */
final class VanillaSources {
    private static final Set<String> MINERALS =
            Set.of(
                    "dirt",
                    "sand",
                    "red_sand",
                    "netherrack",
                    "blackstone",
                    "tuff",
                    "obsidian",
                    "end_stone",
                    "andesite",
                    "diorite",
                    "granite",
                    "ancient_debris",
                    "basalt",
                    "soul_sand",
                    "soul_soil",
                    "coarse_dirt",
                    "rooted_dirt",
                    "mud",
                    "moss_block",
                    "calcite",
                    "dripstone_block",
                    "pointed_dripstone",
                    "amethyst_block",
                    "smooth_basalt",
                    "terracotta",
                    "sandstone",
                    "red_sandstone",
                    "gilded_blackstone",
                    "crimson_nylium",
                    "warped_nylium",
                    "nether_wart_block",
                    "warped_wart_block",
                    "shroomlight",
                    "snow_block",
                    "blue_ice",
                    "nether_gold_ore",
                    "nether_quartz_ore");
    private static final Set<String> PLANTS =
            Set.of(
                    "lily_pad",
                    "bamboo",
                    "sugar_cane",
                    "pumpkin",
                    "brown_mushroom",
                    "red_mushroom",
                    "crimson_fungus",
                    "warped_fungus",
                    "crimson_roots",
                    "warped_roots",
                    "nether_sprouts",
                    "fern",
                    "grass",
                    "vine",
                    "hanging_roots",
                    "glow_lichen",
                    "dead_bush",
                    "azalea",
                    "flowering_azalea",
                    "small_dripleaf",
                    "big_dripleaf",
                    "spore_blossom",
                    "moss_carpet",
                    "pink_petals",
                    "mangrove_roots",
                    "weeping_vines",
                    "twisting_vines");
    private static final Set<String> SELF_SILK =
            Set.of(
                    "ice",
                    "mycelium",
                    "podzol",
                    "grass_block",
                    "amethyst_cluster",
                    "large_amethyst_bud",
                    "medium_amethyst_bud",
                    "small_amethyst_bud",
                    "melon",
                    "mushroom_stem",
                    "red_mushroom_block",
                    "brown_mushroom_block");

    static Source natural(String item, boolean silkAvailable) {
        var id = Targets.id(item).orElse(null);
        if (id == null || !id.getNamespace().equals("minecraft")) return null;
        String path = id.getPath();
        switch (path) {
            case "amethyst_shard":
                return direct("amethyst_cluster", HarvestMode.DROPS);
            case "melon_slice":
                return direct("melon", HarvestMode.DROPS);
            case "gold_nugget":
                return direct("nether_gold_ore", HarvestMode.DROPS);
            case "snowball":
                return direct("snow_block", HarvestMode.SHOVEL);
            case "wheat_seeds":
                return direct("grass", HarvestMode.DROPS);
            case "nether_gold_ore", "nether_quartz_ore":
                return direct(path, HarvestMode.SILK);
            case "gravel":
                return direct(path, HarvestMode.GRAVEL);
            case "stone", "deepslate", "clay", "packed_ice", "glowstone", "snow_block", "blue_ice":
                return silkAvailable ? direct(path, HarvestMode.SILK) : null;
        }
        if (!(ForgeRegistries.ITEMS.getValue(id) instanceof BlockItem block)) return null;
        var state = block.getBlock().defaultBlockState();
        if (state.hasBlockEntity()) return null;
        if (state.is(BlockTags.LEAVES)) return direct(path, HarvestMode.SILK_OR_SHEARS);
        if (SELF_SILK.contains(path)) return direct(path, HarvestMode.SILK);
        if (!(MINERALS.contains(path) || PLANTS.contains(path) || state.is(BlockTags.FLOWERS)))
            return null;
        var drops = LootIndex.get().sources(item);
        for (var drop : drops) {
            if (!drop.group().equals("blocks") || !drop.location().equals(path)) continue;
            HarvestMode mode =
                    drop.silk()
                            ? drop.shears() ? HarvestMode.SILK_OR_SHEARS : HarvestMode.SILK
                            : drop.shears() ? HarvestMode.SHEARS : HarvestMode.AUTO;
            return direct(path, mode);
        }
        // The starter moss block is still obtainable if loot hints failed to load.
        return path.equals("moss_block") ? direct(path, HarvestMode.AUTO) : null;
    }

    static Source direct(String path, HarvestMode mode) {
        return new Source(List.of("minecraft:" + path), mode);
    }

    private VanillaSources() {}
}

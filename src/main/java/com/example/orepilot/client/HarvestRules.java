package com.example.orepilot.client;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

final class HarvestRules {
    static HarvestMode parse(String name) {
        try {
            return HarvestMode.valueOf(name);
        } catch (IllegalArgumentException | NullPointerException bad) {
            return HarvestMode.AUTO;
        }
    }

    static HarvestMode choose(BlockState state) {
        String id = String.valueOf(ForgeRegistries.BLOCKS.getKey(state.getBlock()));
        if (state.is(Blocks.GRAVEL)) return HarvestMode.GRAVEL;
        if (state.is(BlockTags.LEAVES) || state.is(Blocks.COBWEB))
            return HarvestMode.SILK_OR_SHEARS;
        if (state.is(BlockTags.ICE)
                || state.is(Blocks.GRASS_BLOCK)
                || state.is(Blocks.MYCELIUM)
                || state.is(Blocks.PODZOL)
                || state.is(Blocks.SEA_LANTERN)
                || state.is(Blocks.GLASS)
                || id.endsWith("_glass")
                || id.endsWith("_glass_pane")) return HarvestMode.SILK;
        var index = LootIndex.get();
        if (id.endsWith("_ore") || index.boosts(id)) return HarvestMode.FORTUNE;
        for (var drop : index.sources(id)) {
            if (!drop.group().equals("blocks") || !id.equals("minecraft:" + drop.location()))
                continue;
            if (drop.silk() && drop.shears()) return HarvestMode.SILK_OR_SHEARS;
            if (drop.shears()) return HarvestMode.SHEARS;
            if (drop.silk()) return HarvestMode.SILK;
        }
        return HarvestMode.AUTO;
    }

    private HarvestRules() {}
}

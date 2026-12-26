package com.example.orepilot.client;

import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;

/** A tunnel may pass through ordinary ground. Other blocks need an explicit work target. */
final class Terrain {
    static boolean tunnel(BlockState state) {
        return !state.hasBlockEntity()
                && state.getFluidState().isEmpty()
                && (state.is(BlockTags.BASE_STONE_OVERWORLD)
                        || state.is(BlockTags.BASE_STONE_NETHER)
                        || state.is(BlockTags.DIRT)
                        || state.is(BlockTags.SAND)
                        || state.is(Blocks.GRAVEL)
                        || state.is(Blocks.END_STONE)
                        || state.is(Blocks.CLAY)
                        || state.is(Blocks.TUFF)
                        || state.is(Blocks.SANDSTONE)
                        || state.is(Blocks.RED_SANDSTONE)
                        || state.is(Blocks.CALCITE)
                        || state.is(Blocks.DRIPSTONE_BLOCK)
                        || state.is(Blocks.SOUL_SOIL)
                        || state.is(Blocks.SNOW)
                        || state.is(Blocks.SNOW_BLOCK)
                        || state.getBlock() instanceof LeavesBlock);
    }

    static boolean dangerous(BlockState b) {
        return !b.getFluidState().isEmpty()
                || b.is(BlockTags.FIRE)
                || b.is(Blocks.CACTUS)
                || b.is(Blocks.MAGMA_BLOCK)
                || b.is(Blocks.CAMPFIRE)
                || b.is(Blocks.SOUL_CAMPFIRE)
                || b.is(Blocks.POWDER_SNOW)
                || b.is(Blocks.SWEET_BERRY_BUSH)
                || b.is(Blocks.WITHER_ROSE);
    }

    private Terrain() {}
}

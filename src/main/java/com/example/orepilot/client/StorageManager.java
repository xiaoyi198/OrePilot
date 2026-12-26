package com.example.orepilot.client;

import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/**
 * Only index physical locations. Actual contents are known only after the server opens the menu.
 */
final class StorageManager {
    static boolean isStorageBlock(ClientLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos)) return false;
        Block block = level.getBlockState(pos).getBlock();
        if (block instanceof ChestBlock
                || block instanceof BarrelBlock
                || block instanceof ShulkerBoxBlock) return true;
        var id = ForgeRegistries.BLOCKS.getKey(block);
        if (id == null
                || id.getNamespace().equals("minecraft")
                || !(level.getBlockEntity(pos) instanceof Container)) return false;
        String name = id.getPath();
        return name.contains("chest")
                || name.contains("crate")
                || name.contains("barrel")
                || name.contains("storage")
                || name.contains("drawer")
                || name.contains("vault");
    }

    static BlockPos canonical(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock
                && state.getValue(ChestBlock.TYPE) == ChestType.RIGHT) {
            return pos.relative(ChestBlock.getConnectedDirection(state));
        }
        return pos.immutable();
    }

    static Optional<BlockPos> table(ClientLevel level, BlockPos center, int radius) {
        BlockPos nearest = null;
        for (var p :
                BlockPos.betweenClosed(
                        center.offset(-radius, -3, -radius), center.offset(radius, 3, radius))) {
            if (level.hasChunkAt(p)
                    && level.getBlockState(p).is(Blocks.CRAFTING_TABLE)
                    && (nearest == null || p.distSqr(center) < nearest.distSqr(center)))
                nearest = p.immutable();
        }
        return Optional.ofNullable(nearest);
    }

    static Optional<BlockPos> benchSpot(
            ClientLevel level, BlockPos center, BlockPos feet, BlockPos home) {
        BlockPos best = null;
        int r = Math.min(5, OrePilotConfig.STORAGE_SCAN_RADIUS.get());
        for (BlockPos p :
                BlockPos.betweenClosed(center.offset(-r, -1, -r), center.offset(r, 1, r))) {
            if (p.distSqr(feet) < 2
                    || p.distSqr(home) < 2
                    || !level.hasChunkAt(p)
                    || DepotBook.protectedBlock(p)
                    || Terrain.dangerous(level.getBlockState(p.below()))
                    || !level.getBlockState(p).isAir()
                    || !level.getBlockState(p.above()).isAir()
                    || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
                    || level.getBlockState(p.below()).hasBlockEntity()) continue;
            boolean clear = true;
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                if (level.getBlockState(p.relative(dir)).getBlock() instanceof ChestBlock)
                    clear = false;
            }
            if (clear && (best == null || p.distSqr(center) < best.distSqr(center)))
                best = p.immutable();
        }
        return Optional.ofNullable(best);
    }

    private StorageManager() {}
}

package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.*;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/**
 * Bounded harvest of living trees and mature crops. Captured plant identity is checked again on
 * arrival.
 */
final class Grove {
    private record Plant(BlockPos root, Block block, int height, Item seed, Direction support) {}

    private final FieldActions a;
    private final FieldTask job;
    private final boolean timber;
    private final List<String> filter;
    private final List<Plant> plants = new ArrayList<>();
    private final Iterator<BlockPos> scan;
    private Plant plant;
    private BlockPos cutting;
    private int remaining;
    private boolean started;
    private boolean noSeed;

    Grove(FieldActions actions, FieldTask task) {
        this(actions, task, List.of());
    }

    Grove(FieldActions actions, FieldTask task, List<String> filter) {
        this.filter = filter;
        a = actions;
        job = task;
        timber = job.spec.kind() == FieldSpec.Kind.TIMBER;
        int r = job.spec.size();
        BlockPos at = pos(job.spec.origin());
        int dy = timber ? 5 : 3;
        scan = BlockPos.betweenClosed(at.offset(-r, -dy, -r), at.offset(r, dy, r)).iterator();
    }

    boolean inProgress() {
        return plant != null || job.planting != null;
    }

    boolean tick() {
        if (job.planting != null) return replant();
        if (job.progress >= job.limit()) return true;
        if (!started) {
            if (!a.travel.walk(a.mc.player, pos(job.spec.origin()), 3)) return false;
            started = true;
        }
        if (scan.hasNext()) {
            for (int i = 0; i < 750 && scan.hasNext(); i++) {
                BlockPos p = scan.next();
                if (!job.spec.within(point(p)) || job.skipped.contains(point(p)) || !a.available(p))
                    continue;
                var state = a.mc.level.getBlockState(p);
                if (state.isAir() || state.hasBlockEntity()) continue;
                if (!filter.isEmpty()
                        && !filter.contains(
                                String.valueOf(ForgeRegistries.BLOCKS.getKey(state.getBlock()))))
                    continue;
                Plant next = timber ? tree(p, state) : crop(p, state);
                if (next != null) plants.add(next);
            }
            return false;
        }
        if (plant == null) {
            if (plants.isEmpty()) {
                if (job.progress == 0)
                    throw TaskFailure.pause(noSeed ? "seeds" : timber ? "trees" : "crops");
                return true;
            }
            var feet = a.mc.player.blockPosition();
            plant =
                    plants.stream()
                            .min(Comparator.comparingDouble(p -> p.root.distSqr(feet)))
                            .orElseThrow();
            plants.remove(plant);
            remaining = plant.height;
            if (!timber
                    && filter.isEmpty()
                    && plant.support == null
                    && job.spec.replant()
                    && plant.seed != null
                    && InventoryManager.countItem(a.mc.player, plant.seed) == 0) {
                noSeed = true;
                plant = null;
                return false;
            }
        }
        var level = a.mc.level;
        if (cutting != null && !level.getBlockState(cutting).is(plant.block)) {
            a.done();
            job.changed++;
            a.collect(cutting);
            remaining--;
            cutting = null;
            if (remaining == 0) {
                job.progress++;
                if (job.spec.replant() && plant.seed != null) {
                    job.planting = point(plant.root);
                    job.facing = plant.support == null ? null : plant.support.getName();
                    job.sapling = String.valueOf(ForgeRegistries.ITEMS.getKey(plant.seed));
                }
                plant = null;
            }
            return false;
        }
        // Clear from the ground up. A trunk's lower face is exposed by the preceding cut.
        var next = plant.root.above(plant.height - remaining);
        var current = level.getBlockState(next);
        if (!current.is(plant.block)
                || !timber && crop(next, current) == null
                || !a.safeBreak(next)) {
            skip();
            return false;
        }
        if (plant.root.distSqr(a.mc.player.blockPosition()) > 9
                && Hands.hit(a.mc.player, next, false) == null) {
            a.travel.walk(a.mc.player, plant.root, 2);
            return false;
        }
        cutting = next;
        try {
            a.breakBlock(next, timber ? HarvestMode.AUTO : HarvestMode.DROPS);
        } catch (TaskFailure inaccessible) {
            // A blocked tree or a protected crop must not hold the whole pass hostage.
            if (!inaccessible.key.equals("field_stuck") && !inaccessible.key.equals("navigation"))
                throw inaccessible;
            skip();
        }
        return false;
    }

    private void skip() {
        job.skipped.add(point(plant.root));
        plant = null;
        cutting = null;
        a.reset();
    }

    private boolean replant() {
        BlockPos root = pos(job.planting);
        var seed = ForgeRegistries.ITEMS.getValue(Targets.id(job.sapling).orElseThrow());
        var state = a.mc.level.getBlockState(root);
        if (!state.isAir()) {
            if (!(seed instanceof BlockItem planted) || !state.is(planted.getBlock()))
                throw TaskFailure.pause("field_unsafe", root.toShortString());
            a.done();
            job.planting = null;
            return false;
        }
        if (seed == null || InventoryManager.countItem(a.mc.player, seed) == 0) {
            if (!timber) throw TaskFailure.pause("seeds");
            job.planting = null;
            return false;
        }
        if (job.facing != null) {
            Direction side = Direction.byName(job.facing);
            if (side == null
                    || !a.mc.level.getBlockState(root.relative(side)).is(BlockTags.JUNGLE_LOGS))
                throw TaskFailure.pause("seeds");
            a.plantSide(root, seed, side);
            return false;
        }
        if (!(seed instanceof BlockItem bi)
                || !bi.getBlock().defaultBlockState().canSurvive(a.mc.level, root)) {
            com.example.orepilot.OrePilot.LOGGER.debug(
                    "Cannot plant {} at {} above {}",
                    seed,
                    root,
                    a.mc.level.getBlockState(root.below()));
            throw TaskFailure.pause("field_unsafe", root.toShortString());
        }
        a.plant(root, seed);
        return false;
    }

    private Plant crop(BlockPos p, BlockState s) {
        Item seed;
        Direction side = null;
        if (s.getBlock() instanceof CropBlock crop && crop.isMaxAge(s)) {
            seed = seedType(crop, p, s);
            if (seed == Items.AIR || !(seed instanceof BlockItem)) return null;
        } else if (s.is(Blocks.NETHER_WART) && s.getValue(NetherWartBlock.AGE) == 3) {
            seed = Items.NETHER_WART;
        } else if (s.is(Blocks.COCOA) && s.getValue(CocoaBlock.AGE) == 2) {
            seed = Items.COCOA_BEANS;
            side = s.getValue(CocoaBlock.FACING);
        } else if ((s.is(Blocks.SUGAR_CANE) || s.is(Blocks.BAMBOO) || s.is(Blocks.CACTUS))
                && a.mc.level.getBlockState(p.below()).is(s.getBlock())
                && !a.mc.level.getBlockState(p.below(2)).is(s.getBlock())) {
            seed = null;
        } else return null;
        return new Plant(p.immutable(), s.getBlock(), 1, seed, side);
    }

    private Item seedType(CropBlock crop, BlockPos p, BlockState state) {
        if (crop == Blocks.WHEAT) return Items.WHEAT_SEEDS;
        if (crop == Blocks.CARROTS) return Items.CARROT;
        if (crop == Blocks.POTATOES) return Items.POTATO;
        if (crop == Blocks.BEETROOTS) return Items.BEETROOT_SEEDS;
        // Read the same item identity used by pick-block. No stack is inserted into inventory.
        return crop.getCloneItemStack(a.mc.level, p, state).getItem();
    }

    private Plant tree(BlockPos root, BlockState state) {
        var level = a.mc.level;
        if (!state.is(BlockTags.LOGS)
                || root.distSqr(a.home) <= 25
                || !level.getBlockState(root.below()).is(BlockTags.DIRT)) return null;
        var id = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        if (id == null || !id.getPath().endsWith("_log") || id.getPath().startsWith("stripped_"))
            return null;
        int height = 0;
        while (height <= 6 && level.getBlockState(root.above(height)).is(state.getBlock())) {
            var col = root.above(height);
            var log = level.getBlockState(col);
            if (log.hasProperty(BlockStateProperties.AXIS)
                    && log.getValue(BlockStateProperties.AXIS) != Direction.Axis.Y) return null;
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                var neighbor = level.getBlockState(col.relative(dir));
                if (neighbor.hasBlockEntity()
                        || neighbor.is(BlockTags.LOGS)
                        || neighbor.is(BlockTags.PLANKS)
                        || neighbor.is(BlockTags.DOORS)
                        || neighbor.is(BlockTags.FENCES)
                        || neighbor.is(BlockTags.STAIRS)
                        || neighbor.getBlock() instanceof AbstractGlassBlock) return null;
            }
            height++;
        }
        if (height < 2 || height > 6) return null;
        var top = root.above(height);
        int foliage = 0;
        for (BlockPos p : BlockPos.betweenClosed(top.offset(-2, -2, -2), top.offset(2, 2, 2))) {
            var leaf = level.getBlockState(p);
            if (leaf.getBlock() instanceof LeavesBlock && !leaf.getValue(LeavesBlock.PERSISTENT))
                foliage++;
        }
        if (foliage < 5) return null;
        var seedId =
                ResourceLocation.tryParse(
                        id.getNamespace() + ":" + id.getPath().replaceFirst("_log$", "_sapling"));
        Item sapling =
                ForgeRegistries.ITEMS.containsKey(seedId)
                        ? ForgeRegistries.ITEMS.getValue(seedId)
                        : null;
        return new Plant(root.immutable(), state.getBlock(), height, sapling, null);
    }
}

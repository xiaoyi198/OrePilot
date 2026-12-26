package com.example.orepilot.client;

import baritone.api.BaritoneAPI;
import baritone.api.IBaritone;
import baritone.api.Settings;
import baritone.api.pathing.goals.GoalBlock;
import baritone.api.pathing.goals.GoalNear;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/** The only class linked to Baritone. All calls use the published 1.10.5 API. */
final class BaritoneBridge implements AutoCloseable {
    private final IBaritone bot;
    private final Settings settings;
    private final Deque<Runnable> undo = new ArrayDeque<>();
    private boolean moving;
    private final List<Block> foliage =
            ForgeRegistries.BLOCKS.getValues().stream()
                    .filter(b -> b instanceof net.minecraft.world.level.block.LeavesBlock)
                    .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
    private final List<Block> natural = new ArrayList<>(foliage);

    static void check() {
        Settings s = BaritoneAPI.getSettings();
        if (s.maxYLevelWhileMining == null
                || BaritoneAPI.getProvider().getPrimaryBaritone() == null) {
            throw new IllegalStateException("Baritone API 1.10.5");
        }
    }

    BaritoneBridge(java.util.Collection<Block> excluded) {
        check();
        bot = BaritoneAPI.getProvider().getPrimaryBaritone();
        settings = BaritoneAPI.getSettings();
        if (busy()
                || bot.getMineProcess().isActive()
                || bot.getCustomGoalProcess().isActive()
                || bot.getBuilderProcess().isActive()
                || bot.getFollowProcess().isActive()
                || bot.getExploreProcess().isActive()
                || bot.getFarmProcess().isActive()) {
            throw TaskFailure.pause("baritone_busy");
        }
        try {
            override(settings.allowDownward, false);
            override(settings.allowParkour, false);
            override(settings.allowParkourAscend, false);
            override(settings.allowParkourPlace, false);
            override(settings.allowDiagonalAscend, false);
            override(settings.allowDiagonalDescend, false);
            override(settings.allowPlace, false);
            override(settings.allowInventory, false);
            override(settings.allowWaterBucketFall, false);
            override(settings.maxFallHeightNoWater, 2);
            override(settings.assumeWalkOnWater, false);
            override(settings.assumeWalkOnLava, false);
            override(settings.assumeStep, false);
            override(settings.assumeSafeWalk, false);
            override(settings.freeLook, false);
            override(settings.blockFreeLook, false);
            override(settings.autoTool, true);
            override(
                    settings.blockReachDistance, Math.min(4.5f, settings.blockReachDistance.value));
            override(settings.allowBreak, false);
            for (Block block : ForgeRegistries.BLOCKS.getValues()) {
                if (!(block instanceof net.minecraft.world.level.block.LeavesBlock)
                        && Terrain.tunnel(block.defaultBlockState())) natural.add(block);
            }
            override(settings.allowBreakAnyway, foliage);
            override(
                    settings.acceptableThrowawayItems,
                    List.of(Items.DIRT, Items.COBBLESTONE, Items.COBBLED_DEEPSLATE));
            override(settings.renderGoal, false);
            override(settings.renderPath, false);
            override(settings.renderSelectionBoxes, false);
            var protectedBlocks = new ArrayList<>(settings.blocksToDisallowBreaking.value);
            protectedBlocks.addAll(excluded);
            for (Block block : ForgeRegistries.BLOCKS.getValues()) {
                if (block.defaultBlockState().hasBlockEntity()) protectedBlocks.add(block);
            }
            foliage.removeAll(protectedBlocks);
            natural.removeAll(protectedBlocks);
            protectedBlocks.addAll(
                    List.of(
                            Blocks.CHEST,
                            Blocks.TRAPPED_CHEST,
                            Blocks.BARREL,
                            Blocks.ENDER_CHEST,
                            Blocks.CRAFTING_TABLE,
                            Blocks.SPAWNER,
                            Blocks.FURNACE));
            override(settings.blocksToDisallowBreaking, protectedBlocks);
        } catch (RuntimeException | LinkageError failure) {
            close();
            throw failure;
        }
    }

    private <T> void override(Settings.Setting<T> option, T value) {
        T original = option.value;
        undo.push(() -> option.value = original);
        option.value = value;
    }

    void go(BlockPos pos, int radius, boolean tunnel, boolean rescue, boolean strict) {
        cancel();
        var player = net.minecraft.client.Minecraft.getInstance().player;
        if (player != null && DepotBook.nearProtected(player.blockPosition(), pos)) {
            strict = true;
            rescue = false;
        }
        // A general break grant can cut corners through a house between two
        // accepted waypoints. Keep permission limited to the same terrain as the planner.
        settings.allowBreak.value = false;
        settings.allowPlace.value = rescue;
        settings.allowBreakAnyway.value = strict ? List.of() : rescue || tunnel ? natural : foliage;
        com.example.orepilot.OrePilot.LOGGER.debug(
                "Waypoint {} r={} dig={} recovery={}", pos, radius, tunnel, rescue);
        moving = true;
        bot.getCustomGoalProcess()
                .setGoalAndPath(radius == 0 ? new GoalBlock(pos) : new GoalNear(pos, radius));
    }

    boolean busy() {
        var path = bot.getPathingBehavior();
        return path.isPathing() || path.getInProgress().isPresent();
    }

    void cancel() {
        if (!moving) return;
        bot.getPathingBehavior().cancelEverything();
        moving = false;
        settings.allowBreak.value = false;
        settings.allowPlace.value = false;
        settings.allowBreakAnyway.value = foliage;
    }

    @Override
    public void close() {
        try {
            cancel();
        } finally {
            while (!undo.isEmpty()) undo.pop().run();
        }
    }
}

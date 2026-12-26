package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.*;

import com.example.orepilot.OrePilot;
import com.example.orepilot.client.TunnelPlanner.Cell;
import com.example.orepilot.client.TunnelPlanner.Point;
import com.example.orepilot.config.MiningProfile;
import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.*;

final class MiningJob {
    private final Minecraft mc;
    private final Travel travel;
    private final MiningProfile profile;
    private final Set<Block> targets, excluded;
    private final BlockPos home;
    private final Set<Point> rejected = new HashSet<>();
    private final List<Point> candidates = new ArrayList<>();
    private final List<Point> vein = new ArrayList<>();
    private final Deque<Point> path = new ArrayDeque<>();
    private OreSurvey survey;
    private MiningAtlas atlas;
    private MineMemory memory;
    private final Set<Point> badFrontiers = new HashSet<>();
    private final boolean persistent;
    private TunnelPlanner planner;
    private Point target;
    private boolean prospecting, attacking, missingTool;
    private int failed, exploration, digTicks, cooldown, plans;
    private BlockPos pickup;
    private int pickupUntil;
    private int dropSeen;
    private BlockPos pickupStance;
    private UUID chosenDrop;
    String expectedItem;
    boolean inferredSource;

    boolean pendingPickup() {
        return pickup != null;
    }

    private int clearedAt = -1, rollbacks;
    private final Map<UUID, Integer> missedDrops = new HashMap<>();
    private final Direction heading;
    int mined;
    HarvestMode requested;
    MossPlot plot;
    boolean demand;
    private final Map<Block, HarvestMode> preferences = new HashMap<>();
    private HarvestMode missingMode = HarvestMode.AUTO;
    private BlockState missingState;

    Supplies.Need toolRequest() {
        return missingState == null ? null : Supplies.forBlock(missingState, missingMode);
    }

    Component detail = Component.empty();

    MiningJob(
            Minecraft mc, Travel travel, MiningProfile profile, Set<Block> targets, BlockPos home) {
        this.mc = mc;
        this.travel = travel;
        this.profile = profile;
        requested = HarvestRules.parse(profile.harvestMode);
        this.targets = targets;
        excluded = Targets.expand(profile.oreBlacklist);
        this.home = home;
        persistent =
                !targets.isEmpty()
                        && targets.stream()
                                .allMatch(
                                        b -> {
                                            String id =
                                                    String.valueOf(
                                                            net.minecraftforge.registries
                                                                    .ForgeRegistries.BLOCKS
                                                                    .getKey(b));
                                            return id.endsWith("_ore")
                                                    || b == Blocks.ANCIENT_DEBRIS
                                                    || b.defaultBlockState()
                                                            .is(
                                                                    net.minecraftforge.common.Tags
                                                                            .Blocks.ORES);
                                        });
        heading = mc.player.getDirection();
    }

    boolean confirming() {
        return target != null
                && !prospecting
                && mc.level.hasChunkAt(pos(target))
                && !targets.contains(mc.level.getBlockState(pos(target)).getBlock());
    }

    boolean tick() {
        LocalPlayer player = mc.player;
        if (memory == null) {
            if (persistent)
                atlas = new MiningAtlas(AutomationController.INSTANCE.world(), profile, targets);
            memory = atlas == null ? new MineMemory() : atlas.memory;
            OrePilot.LOGGER.debug(
                    "Survey memory: {} empty sections, {} mined, {} visited",
                    memory.sections(),
                    memory.cleared(),
                    memory.sites());
        }
        if (player.onGround()) memory.walk(point(player.blockPosition()));
        if (atlas != null) atlas.flush(travel.clock, false);
        if (cooldown > 0) {
            cooldown--;
            return false;
        }
        if (pickup != null) {
            if (collect(player)) return false;
            pickup = null;
            travel.stop();
            return false;
        }
        if (target == null) {
            if (!choose(player)) return false;
            if (target == null) return true;
        }
        BlockPos goal = pos(target);
        if (!mc.level.hasChunkAt(goal)) {
            reject();
            return false;
        }
        if (!prospecting && !targets.contains(mc.level.getBlockState(goal).getBlock())) {
            // Client prediction may remove a block for a frame before the server
            // restores it. Never persist that transient state as an exhausted vein.
            release();
            if (clearedAt < 0) clearedAt = travel.clock;
            if (travel.clock - clearedAt < 5) return false;
            OrePilot.LOGGER.debug("Cleared {} at {}", target, player.blockPosition());
            mined++;
            memory.markMined(target);
            pickup = goal;
            pickupUntil = travel.clock + 160;
            pickupStance = null;
            chosenDrop = null;
            dropSeen = 0;
            failed = exploration = 0;
            finishTarget();
            cooldown = 8;
            return false;
        }
        if (clearedAt >= 0) {
            clearedAt = -1;
            digTicks = 0;
            if (++rollbacks > 2) {
                reject();
                return false;
            }
        }
        if (!prospecting && tryMine(player, goal)) return false;
        release();
        if (planner == null && path.isEmpty()) {
            Point feet = stance(point(player.blockPosition()));
            if (feet == null || ++plans > 3) {
                reject();
                return false;
            }
            planner =
                    new TunnelPlanner(
                            point(player.blockPosition()), feet, this::tunnelCell, memory::gallery);
        }
        if (planner != null) {
            List<Point> result = planner.advance(64);
            if (result == null) return false;
            planner = null;
            if (result.size() < 2) {
                reject();
                return false;
            }
            path.addAll(TunnelPlanner.waypoints(result));
        }
        BlockPos step = pos(path.getFirst());
        if (!cell(point(step)).passable()
                || !cell(point(step.above())).passable()
                || !cell(point(step.below())).floor()) {
            reject();
            return false;
        }
        if (player.blockPosition().distSqr(step) > 64) {
            interrupt();
            return false;
        }
        try {
            if (travel.reach(
                    player,
                    step,
                    0,
                    plot == null
                            && (step.distSqr(home) > 25
                                    || mc.level.getBlockState(step).getBlock()
                                            instanceof LeavesBlock))) {
                path.removeFirst();
                if (path.isEmpty() && prospecting) {
                    memory.visit(point(player.blockPosition()));
                    finishTarget();
                    rejected.clear();
                }
            }
        } catch (TaskFailure stuck) {
            reject();
        }
        return false;
    }

    private boolean collect(LocalPlayer p) {
        if (p.getInventory().getFreeSlot() < 0) return false;
        missedDrops.values().removeIf(expiry -> expiry <= travel.clock);
        var items =
                mc.level.getEntitiesOfClass(
                        ItemEntity.class,
                        new AABB(pickup).inflate(2, 4, 2),
                        e ->
                                e.isAlive()
                                        && e.distanceToSqr(p) <= 49
                                        && !e.isInLava()
                                        && !e.isInWater()
                                        && (expectedItem == null
                                                || expectedItem.equals(
                                                        RecipeCatalog.id(e.getItem()))
                                                || inferredSource
                                                        && e.tickCount <= 100
                                                        && e.blockPosition().distSqr(pickup) <= 4)
                                        && !missedDrops.containsKey(e.getUUID()));
        var drop =
                items.stream()
                        .min(
                                Comparator.comparingDouble(
                                        e ->
                                                e.getUUID().equals(chosenDrop)
                                                        ? -1
                                                        : e.distanceToSqr(p)
                                                                + 2
                                                                        * e.blockPosition()
                                                                                .distSqr(pickup)
                                                                + (expectedItem == null
                                                                                || expectedItem
                                                                                        .equals(
                                                                                                RecipeCatalog
                                                                                                        .id(
                                                                                                                e
                                                                                                                        .getItem()))
                                                                        ? 0
                                                                        : 100)))
                        .orElse(null);
        if (drop == null) return chosenDrop == null && travel.clock < pickupUntil - 147;
        if (!drop.getUUID().equals(chosenDrop)) {
            chosenDrop = drop.getUUID();
            pickupStance = null;
            dropSeen = travel.clock;
        }
        if (travel.clock >= pickupUntil) return missed(drop);
        if (!drop.onGround() && travel.clock - dropSeen < 15) return true;
        if (p.getBoundingBox().inflate(0.95, 0.44, 0.95).intersects(drop.getBoundingBox())) {
            travel.stop();
            return true;
        }
        var feet = drop.blockPosition();
        // A drop in a one-block seam can be horizontally touching the player,
        // but vertically outside the pickup box. Finish the last stair first.
        if (pickupStance == null || pickupStance.distSqr(feet) > 1) {
            pickupStance = pickupSpot(p, feet);
            if (pickupStance == null) return missed(drop);
            OrePilot.LOGGER.debug("Pickup {} at {} via {}", drop.getItem(), feet, pickupStance);
        }
        detail = Component.translatable("activity.orepilot.pickup");
        boolean open =
                cell(point(pickupStance)) == Cell.OPEN
                        && cell(point(pickupStance.above())) == Cell.OPEN;
        try {
            if (!travel.reach(p, pickupStance, 0, !open)) return true;
        } catch (TaskFailure inaccessible) {
            if (!inaccessible.key.equals("navigation")) throw inaccessible;
            return missed(drop);
        }
        if (!pickupStance.equals(feet) && travel.clock - dropSeen > 25) {
            if (validSpot(feet, true)) pickupStance = feet;
            else return missed(drop);
        }
        return true;
    }

    private BlockPos pickupSpot(LocalPlayer p, BlockPos drop) {
        if (validSpot(drop, false)) return drop;
        // Prefer an existing opening next to the drop over another cut. The
        // item must actually overlap a player standing near the centre of it.
        for (var side : Direction.Plane.HORIZONTAL) {
            var near = drop.relative(side);
            if (!near.equals(p.blockPosition()) && validSpot(near, false)) return near;
        }
        if (validSpot(drop, true)) return drop;
        return null;
    }

    private boolean validSpot(BlockPos at, boolean allowHeadroom) {
        if (cell(point(at)) != Cell.OPEN || !cell(point(at.below())).floor()) return false;
        var above = tunnelCell(point(at.above()));
        if (above == Cell.OPEN) return true;
        return allowHeadroom
                && above == Cell.ROCK
                && at.distSqr(home) > 25
                && plot == null
                && Terrain.tunnel(mc.level.getBlockState(at.above()))
                && Math.abs(mc.player.getBlockY() - at.getY()) <= 1;
    }

    private boolean missed(ItemEntity drop) {
        missedDrops.put(drop.getUUID(), travel.clock + 600);
        if (demand
                && expectedItem != null
                && expectedItem.equals(RecipeCatalog.id(drop.getItem()))
                && drop.isAlive()
                && drop.distanceToSqr(mc.player) < 49) {
            throw TaskFailure.pause(
                    "pickup_blocked",
                    drop.getItem().getHoverName(),
                    drop.blockPosition().toShortString());
        }
        return false;
    }

    private boolean choose(LocalPlayer player) {
        Point here = point(player.blockPosition());
        if (vein.isEmpty() && candidates.isEmpty() && plot != null) {
            detail = Component.translatable("activity.orepilot.grow_moss");
            if (!plot.tick(mc, travel, candidates)) return false;
        }
        if (vein.isEmpty() && candidates.isEmpty()) {
            if (survey == null) {
                survey =
                        new OreSurvey(
                                mc.level,
                                player.blockPosition(),
                                home,
                                targets,
                                profile,
                                rejected,
                                persistent ? memory : null);
                detail = Component.translatable("activity.orepilot.scanning");
                missingTool = false;
                missingState = null;
            }
            if (!survey.advance(mc.level)) return false;
            memory.visit(here);
            candidates.addAll(survey.drain());
            Map<BlockState, Boolean> harvestable = new IdentityHashMap<>();
            candidates.removeIf(
                    p -> {
                        BlockState state = mc.level.getBlockState(pos(p));
                        if (!targets.contains(state.getBlock())) return true;
                        if (!harvestable.computeIfAbsent(state, this::harvestable)) {
                            missingState = state;
                            missingMode = mode(state);
                            missingTool = true;
                            return true;
                        }
                        return false;
                    });
            if (candidates.isEmpty() && survey.hasMore()) return false;
            survey = null;
            if (candidates.isEmpty()) {
                if (missingTool) throw TaskFailure.pause("tool_needed", label(missingMode));
                if (demand && targets.contains(Blocks.MOSS_BLOCK))
                    throw TaskFailure.pause("moss_search");
                if (profile.stopWhenTargetsExhausted) return true;
                if (++exploration > 16) throw TaskFailure.pause("no_ore");
                int y = Math.max(profile.minY, Math.min(profile.maxY, here.y()));
                target =
                        memory.frontiers(here, heading.getStepX(), heading.getStepZ(), y).stream()
                                .filter(p -> !badFrontiers.contains(MineMemory.site(p)))
                                .map(this::frontier)
                                .filter(Objects::nonNull)
                                .findFirst()
                                .orElseThrow(() -> TaskFailure.pause("explored"));
                prospecting = true;
                detail = Component.translatable("activity.orepilot.prospect", exploration);
                return true;
            }
        }
        if (vein.isEmpty()) {
            var selected = VeinSelector.choose(here, candidates).orElseThrow();
            vein.addAll(selected.blocks());
            candidates.removeAll(new HashSet<>(vein));
        }
        target =
                vein.stream()
                        .min(Comparator.comparingInt(p -> VeinSelector.travelCost(here, p)))
                        .orElseThrow();
        vein.remove(target);
        BlockState state = mc.level.getBlockState(pos(target));
        if (!targets.contains(state.getBlock()) || !harvestable(state)) {
            target = null;
            return false;
        }
        OrePilot.LOGGER.debug(
                "Selected {} at {} ({} adjacent)", state.getBlock(), target, vein.size());
        detail =
                Component.translatable(
                        "activity.orepilot.seam",
                        state.getBlock().getName(),
                        vein.size() + 1,
                        pos(target).toShortString());
        return true;
    }

    private Point frontier(Point ideal) {
        // On surface terrain a flat 12-block projection often ends in mid-air.
        for (int dy : new int[] {0, -1, 1, -2, 2, -3, 3, -4, 4}) {
            Point feet = ideal.offset(0, dy, 0);
            if (tunnelCell(feet).passable()
                    && tunnelCell(feet.offset(0, 1, 0)).passable()
                    && cell(feet.offset(0, -1, 0)).floor()) return feet;
        }
        return null;
    }

    private boolean harvestable(BlockState state) {
        return InventoryManager.best(mc.player, state, mode(state)) != null;
    }

    private HarvestMode mode(BlockState state) {
        if (requested != HarvestMode.AUTO) return requested;
        return preferences.computeIfAbsent(state.getBlock(), block -> HarvestRules.choose(state));
    }

    static Component label(HarvestMode mode) {
        return Component.translatable("harvest.orepilot." + mode.name().toLowerCase(Locale.ROOT));
    }

    private boolean tryMine(LocalPlayer player, BlockPos goal) {
        if (mc.screen != null || goal.equals(player.blockPosition().below())) return false;
        if (rollbacks > 0
                && player.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(goal)) > 10)
            return false;
        BlockHitResult hit = Hands.hit(player, goal, false);
        if (hit == null || cell(target) != Cell.ROCK) return false;
        if (goal.equals(player.blockPosition().above()) && !player.onGround()) return false;
        travel.stop();
        if (digTicks == 0)
            OrePilot.LOGGER.debug("Mining visible {} from {}", goal, player.blockPosition());
        if (++digTicks > 400) {
            reject();
            return true;
        }
        var state = mc.level.getBlockState(goal);
        if (!InventoryManager.equipBest(mc, player, state, mode(state))) return true;
        Hands.aim(player, hit.getLocation());
        if (mc.hitResult instanceof BlockHitResult actual
                && actual.getType() == HitResult.Type.BLOCK
                && actual.getBlockPos().equals(goal)) {
            mc.options.keyAttack.setDown(true);
            attacking = true;
        } else release();
        return true;
    }

    private Point stance(Point here) {
        if (prospecting) return target;
        if (cell(target) != Cell.ROCK) return null;
        // The ore may be against the base boundary, in the ceiling or suspended over a cave.
        // Search for a place to stand and mine it without needing to stand inside the block.
        Point best = null;
        int cost = Integer.MAX_VALUE;
        for (int[] offset : STANCES) {
            Point next = target.offset(offset[0], offset[1], offset[2]);
            int score = VeinSelector.travelCost(here, next);
            if (score >= cost
                    || next.equals(here)
                    || !cell(next.offset(0, -1, 0)).floor()
                    || !tunnelCell(next).passable()
                    || !tunnelCell(next.offset(0, 1, 0)).passable()) continue;
            best = next;
            cost = score;
        }
        return best;
    }

    private static final int[][] STANCES = {
        {0, 0, 0}, {0, -1, 0}, {0, -2, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {1, -1, 0},
        {-1, -1, 0}, {0, -1, 1}, {0, -1, -1}
    };

    // The travel driver may tunnel through stone but may not choose a tool for our target.
    private Cell tunnelCell(Point p) {
        Cell type = cell(p);
        return type == Cell.ROCK && targets.contains(mc.level.getBlockState(pos(p)).getBlock())
                ? Cell.FLOOR_ONLY
                : type;
    }

    private Cell cell(Point p) {
        BlockPos at = pos(p);
        var level = mc.level;
        if (level.isOutsideBuildHeight(at)
                || !level.hasChunkAt(at)
                || !level.getWorldBorder().isWithinBounds(at)) return Cell.DANGER;
        BlockState state = level.getBlockState(at);
        if (Terrain.dangerous(state)) return Cell.DANGER;
        if (state.isAir()
                || !targets.contains(state.getBlock())
                        && state.getCollisionShape(level, at).isEmpty()
                        && state.canBeReplaced()) return Cell.OPEN;
        if (DepotBook.protectedBlock(at)
                || excluded.contains(state.getBlock())
                || plot != null && !targets.contains(state.getBlock()))
            return state.isFaceSturdy(level, at, Direction.UP) ? Cell.FLOOR_ONLY : Cell.DANGER;
        if (state.getBlock() instanceof LeavesBlock) return Cell.ROCK;
        if (!targets.contains(state.getBlock()) && !Terrain.tunnel(state))
            return state.isFaceSturdy(level, at, Direction.UP) ? Cell.FLOOR_ONLY : Cell.DANGER;
        if (state.hasBlockEntity()
                || state.getDestroySpeed(level, at) < 0
                || at.distSqr(home) <= 25
                || state.is(Blocks.CRAFTING_TABLE)
                || !InventoryManager.canHarvest(mc.player, state))
            return state.isFaceSturdy(level, at, Direction.UP) ? Cell.FLOOR_ONLY : Cell.DANGER;
        for (Direction side : Direction.values()) {
            if (side == Direction.DOWN) continue;
            var neighbor = level.getBlockState(at.relative(side));
            if (Terrain.dangerous(neighbor)
                    || side == Direction.UP && neighbor.getBlock() instanceof FallingBlock)
                return Cell.FLOOR_ONLY;
        }
        return Cell.ROCK;
    }

    private void reject() {
        OrePilot.LOGGER.debug("Unreachable target {} from {}", target, mc.player.blockPosition());
        if (!prospecting) rejected.add(target);
        else badFrontiers.add(MineMemory.site(target));
        finishTarget();
        if (++failed > OrePilotConfig.MAX_RETRIES.get() * 3) throw TaskFailure.pause("no_route");
    }

    private void finishTarget() {
        interrupt();
        target = null;
        prospecting = false;
        digTicks = plans = rollbacks = 0;
        clearedAt = -1;
    }

    void suspend() {
        // Returning from danger or from a station is not a route-planning failure.
        plans = digTicks = 0;
        interrupt();
    }

    void interrupt() {
        release();
        travel.stop();
        planner = null;
        path.clear();
        survey = null;
    }

    void saveMemory() {
        if (atlas != null) atlas.flush(travel.clock, true);
    }

    void release() {
        if (attacking) mc.options.keyAttack.setDown(false);
        attacking = false;
    }
}

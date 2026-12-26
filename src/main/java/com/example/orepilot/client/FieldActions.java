package com.example.orepilot.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.phys.*;

import java.util.*;

/** Reusable, paced survival interactions. Every action waits for observable world state. */
final class FieldActions {
    final Minecraft mc;
    final Travel travel;
    final BlockPos home;
    private final Set<Block> excluded;
    private BlockPos focus;
    private int began, attempts, acted;
    private boolean attacking, aimed, stepping;
    private int cooldown;
    private BlockPos loot;
    private int lootUntil, lootStarted;
    String expected;
    int completed;

    FieldActions(Minecraft mc, Travel travel, BlockPos home, Set<Block> excluded) {
        this.mc = mc;
        this.travel = travel;
        this.home = home;
        this.excluded = excluded;
    }

    boolean ready() {
        stopStep();
        if (travel.clock < cooldown) return false;
        if (loot != null
                && travel.clock < lootUntil
                && mc.player.getInventory().getFreeSlot() >= 0) {
            var item =
                    mc
                            .level
                            .getEntitiesOfClass(
                                    ItemEntity.class,
                                    new AABB(loot)
                                            .inflate(
                                                    expected == null ? 1.8 : 4,
                                                    3,
                                                    expected == null ? 1.8 : 4),
                                    e ->
                                            e.isAlive()
                                                    && !e.isInLava()
                                                    && e.distanceToSqr(mc.player) <= 56
                                                    && (expected == null
                                                            || expected.equals(
                                                                    RecipeCatalog.id(e.getItem()))))
                            .stream()
                            .min(Comparator.comparingDouble(e -> e.distanceToSqr(mc.player)))
                            .orElse(null);
            if (item != null) {
                var feet = item.blockPosition();
                if (travel.clock == lootStarted + 16 || travel.clock == lootUntil - 2)
                    com.example.orepilot.OrePilot.LOGGER.debug(
                            "Collect {} at {} from {}",
                            item.getItem(),
                            item.position(),
                            mc.player.position());
                var player = mc.player;
                if (!player.getBoundingBox()
                        .inflate(0.9, 0.3, 0.9)
                        .intersects(item.getBoundingBox())) {
                    var target = pickupSpot(feet);
                    if (target != null
                            && !player.blockPosition().equals(target)
                            && (target.equals(feet)
                                    || target.distSqr(player.blockPosition()) > 1)) {
                        travel.walk(player, target, 0);
                        return false;
                    }
                    if (shortStep(item)) return false;
                    if (target != null && !player.blockPosition().equals(target)) {
                        travel.walk(player, target, 0);
                        return false;
                    }
                }
                // The server may already have removed the entity but not yet sent the
                // slot change. Keep the last target until this interaction settles.
                travel.stop();
                return false;
            }
        }
        if (loot != null && expected != null && travel.clock < lootStarted + 22) return false;
        if (loot != null) {
            travel.stop();
            loot = null;
        }
        return true;
    }

    private void stopStep() {
        if (stepping) mc.options.keyUp.setDown(false);
        stepping = false;
    }

    // GoalBlock stops at the near edge of a cell, which can still be too far to pick
    // up an item on a furrow. Take the last steps with the ordinary forward key.
    private boolean shortStep(ItemEntity item) {
        var p = mc.player;
        var delta = item.position().subtract(p.position());
        if (!p.onGround()
                || delta.horizontalDistanceSqr() > 4.5
                || delta.horizontalDistanceSqr() < 0.35
                || Math.abs(delta.y) > 1.1) return false;
        var ahead = p.position().add(delta.multiply(1, 0, 1).normalize().scale(0.61));
        var next = BlockPos.containing(ahead.x, p.getY() + 0.2, ahead.z);
        var floor = next.below();
        if (!available(next) || !clear(next) || !clear(next.above())) return false;
        var state = mc.level.getBlockState(floor);
        if (!state.getFluidState().isEmpty()
                || !state.isFaceSturdy(mc.level, floor, Direction.UP)
                        && !state.is(net.minecraft.world.level.block.Blocks.FARMLAND)
                        && !state.is(net.minecraft.world.level.block.Blocks.SOUL_SAND)
                || state.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK)
                || state.is(net.minecraft.world.level.block.Blocks.CACTUS)) return false;
        travel.stop();
        Hands.aim(p, item.position());
        mc.options.keyUp.setDown(true);
        stepping = true;
        return true;
    }

    private BlockPos pickupSpot(BlockPos drop) {
        var player = mc.player;
        if (walkable(drop) && Math.abs(drop.getY() - player.getBlockY()) <= 1) return drop;
        if (walkable(drop.above())
                && Math.abs(drop.getY() + 1 - player.getBlockY()) <= 1
                && (mc.level
                                .getBlockState(drop)
                                .is(net.minecraft.world.level.block.Blocks.SOUL_SAND)
                        || mc.level
                                .getBlockState(drop)
                                .is(net.minecraft.world.level.block.Blocks.FARMLAND)))
            return drop.above();
        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(drop.offset(-1, -2, -1), drop.offset(1, 1, 1))) {
            if (walkable(pos)
                    && Math.abs(pos.getY() - player.getBlockY()) <= 1
                    && !mc.level
                            .getBlockState(pos.below())
                            .is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK))
                candidates.add(pos.immutable());
        }
        return candidates.stream()
                .min(
                        Comparator.comparingDouble(
                                p -> p.distSqr(drop) * 3 + p.distSqr(player.blockPosition())))
                .orElse(null);
    }

    void collect(BlockPos pos) {
        loot = pos.immutable();
        lootStarted = travel.clock;
        lootUntil = travel.clock + (expected == null ? 54 : 88);
        cooldown = travel.clock + 10;
    }

    void focus(BlockPos pos) {
        if (!pos.equals(focus)) {
            reset();
            focus = pos.immutable();
            began = travel.clock;
        }
        if (travel.clock - began > 500 || attempts > 3)
            throw TaskFailure.pause("field_stuck", pos.toShortString());
    }

    boolean safeBreak(BlockPos p) {
        if (!available(p)
                || DepotBook.protectedBlock(p)
                || p.equals(home)
                || p.equals(home.below())) return false;
        var state = mc.level.getBlockState(p);
        if (!state.getFluidState().isEmpty()
                || state.hasBlockEntity()
                || excluded.contains(state.getBlock())
                || state.getDestroySpeed(mc.level, p) < 0) return false;
        for (var d : Direction.values()) {
            if (d == Direction.DOWN) continue;
            var side = p.relative(d);
            if (!available(side)) return false;
            var n = mc.level.getBlockState(side);
            if (!n.getFluidState().isEmpty()
                    || d == Direction.UP && n.getBlock() instanceof FallingBlock) return false;
        }
        return true;
    }

    boolean permitted(BlockPos p) {
        return available(p) && !excluded.contains(mc.level.getBlockState(p).getBlock());
    }

    boolean available(BlockPos p) {
        return !mc.level.isOutsideBuildHeight(p)
                && mc.level.hasChunkAt(p)
                && mc.level.getWorldBorder().isWithinBounds(p);
    }

    private boolean clear(BlockPos p) {
        var state = mc.level.getBlockState(p);
        return state.getFluidState().isEmpty()
                && state.getCollisionShape(mc.level, p).isEmpty()
                && !state.is(net.minecraft.tags.BlockTags.FIRE)
                && !state.is(net.minecraft.world.level.block.Blocks.SWEET_BERRY_BUSH)
                && !state.is(net.minecraft.world.level.block.Blocks.WITHER_ROSE);
    }

    boolean walkable(BlockPos pos) {
        return available(pos)
                && clear(pos)
                && clear(pos.above())
                && mc.level
                        .getBlockState(pos.below())
                        .isFaceSturdy(mc.level, pos.below(), Direction.UP);
    }

    BlockHitResult aim(BlockPos p, boolean top) {
        var player = mc.player;
        var hit = Hands.hit(player, p, top);
        if (hit == null || !top && p.equals(player.blockPosition().below())) {
            release();
            if (p.distSqr(player.blockPosition()) > 9) {
                travel.walk(player, p, 2);
                return null;
            }
            // Pick a different side without digging a path through a field or fence.
            List<BlockPos> options = new ArrayList<>();
            for (var dir : Direction.Plane.HORIZONTAL) {
                for (int dy : new int[] {0, 1, -1}) {
                    var feet = p.relative(dir).offset(0, dy, 0);
                    if (walkable(feet) && !feet.equals(player.blockPosition())) options.add(feet);
                }
            }
            var to =
                    options.stream()
                            .min(Comparator.comparingDouble(a -> a.distSqr(player.blockPosition())))
                            .orElseThrow(() -> TaskFailure.pause("field_stuck", p.toShortString()));
            travel.walk(player, to, 0);
            return null;
        }
        travel.stop();
        Hands.aim(player, hit.getLocation());
        if (!aimed) {
            aimed = true;
            return null;
        }
        return hit;
    }

    void breakBlock(BlockPos pos, HarvestMode mode) {
        breakBlock(pos, mode, false);
    }

    void breakBlock(BlockPos pos, HarvestMode mode, boolean curing) {
        focus(pos);
        if (!(curing ? Conversion.curingCell(this, pos) : safeBreak(pos)))
            throw TaskFailure.pause("field_unsafe", pos.toShortString());
        if (aim(pos, false) == null) return;
        var state = mc.level.getBlockState(pos);
        if (!InventoryManager.equipBest(mc, mc.player, state, mode)) {
            release();
            return;
        }
        if (mc.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK
                && pos.equals(hit.getBlockPos())) {
            mc.options.keyAttack.setDown(true);
            attacking = true;
        } else release();
    }

    void plantSide(BlockPos pos, Item item, Direction support) {
        focus(pos);
        if (acted > 0 && travel.clock - acted < 14) return;
        BlockPos log = pos.relative(support);
        if (!permitted(pos) || !mc.level.getBlockState(pos).isAir())
            throw TaskFailure.pause("seeds");
        var face = support.getOpposite();
        Vec3 aim = Vec3.atCenterOf(log).relative(face, 0.49);
        var p = mc.player;
        var hit =
                mc.level.clip(
                        new net.minecraft.world.level.ClipContext(
                                p.getEyePosition(),
                                aim,
                                net.minecraft.world.level.ClipContext.Block.OUTLINE,
                                net.minecraft.world.level.ClipContext.Fluid.NONE,
                                p));
        if (!log.equals(hit.getBlockPos())
                || hit.getDirection() != face
                || hit.getLocation().distanceToSqr(p.getEyePosition())
                        > Math.pow(Math.min(4.5, p.getBlockReach()), 2)) {
            BlockPos foot = pos.relative(face).atY(p.getBlockY());
            if (!walkable(foot) || foot.equals(p.blockPosition()))
                throw TaskFailure.pause("field_stuck", pos.toShortString());
            travel.walk(p, foot, 0);
            return;
        }
        travel.stop();
        Hands.aim(p, hit.getLocation());
        if (!InventoryManager.select(mc, s -> s.is(item) && RecipeCatalog.basic(s))) return;
        if (!(mc.hitResult instanceof BlockHitResult pick)
                || !log.equals(pick.getBlockPos())
                || pick.getDirection() != face) return;
        Hands.interact(mc, hit);
        attempts++;
        acted = travel.clock;
        cooldown = travel.clock + 6;
    }

    void plant(BlockPos pos, Item item) {
        focus(pos);
        if (acted > 0 && travel.clock - acted < 14) return;
        var state = mc.level.getBlockState(pos);
        boolean flowing =
                item instanceof net.minecraft.world.item.BlockItem bi
                        && bi.getBlock()
                                instanceof net.minecraft.world.level.block.ConcretePowderBlock
                        && state.is(net.minecraft.world.level.block.Blocks.WATER)
                        && !state.getFluidState().isSource()
                        && Conversion.curingCell(this, pos);
        if (!available(pos)
                || DepotBook.protectedBlock(pos)
                || !(state.isAir() || flowing)
                || mc.level.getBlockState(pos.below()).hasBlockEntity()) {
            com.example.orepilot.OrePilot.LOGGER.debug(
                    "Cannot place {} at {} in {}", item, pos, state);
            throw TaskFailure.pause("field_unsafe", pos.toShortString());
        }
        // A player collecting a drop can now occupy the planting spot. Move to a dry
        // neighbour before placing, including fractional-height farmland.
        boolean plant =
                item instanceof net.minecraft.world.item.BlockItem planting
                        && planting.getBlock() instanceof net.minecraft.world.level.block.BushBlock;
        // Empty collision crops can be planted even while the player straddles a cell.
        if (!plant && mc.player.getBoundingBox().intersects(new AABB(pos))) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                var feet = pos.relative(side);
                if (!feet.equals(mc.player.blockPosition())
                        && walkable(feet)
                        && !mc.level
                                .getBlockState(feet.below())
                                .is(net.minecraft.world.level.block.Blocks.FARMLAND)) {
                    travel.walk(mc.player, feet, 0);
                    return;
                }
            }
            throw TaskFailure.pause("field_stuck", pos.toShortString());
        }
        var hit = aim(pos.below(), true);
        if (hit == null || !InventoryManager.select(mc, s -> s.is(item) && RecipeCatalog.basic(s)))
            return;
        if (InventoryManager.countItem(mc.player, item) == 0)
            throw TaskFailure.pause("missing_item", item.getDescription());
        Hands.interact(mc, hit);
        attempts++;
        acted = travel.clock;
        cooldown = travel.clock + 6;
    }

    void done() {
        completed++;
        reset();
    }

    void reset() {
        release();
        travel.stop();
        focus = null;
        aimed = false;
        attempts = acted = 0;
    }

    void release() {
        stopStep();
        if (attacking) mc.options.keyAttack.setDown(false);
        attacking = false;
    }
}

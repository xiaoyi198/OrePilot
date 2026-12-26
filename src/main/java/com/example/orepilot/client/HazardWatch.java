package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.*;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;

/** Use only loaded terrain and walkable exits. A sealed lava pocket is not an evacuation. */
final class HazardWatch {
    private final Minecraft mc;
    private final Travel travel;
    private final BlockPos home;
    private int next;
    private BlockPos danger, destination;
    private int attempts, stable, started;
    private boolean jumping, swimming;
    private BlockPos swimFrom, swimTo, shore;
    private int swimTick;

    HazardWatch(Minecraft mc, Travel travel, BlockPos home) {
        this.mc = mc;
        this.travel = travel;
        this.home = home;
    }

    private static boolean damaging(BlockState b) {
        return b.getFluidState().is(FluidTags.LAVA)
                || b.is(BlockTags.FIRE)
                || b.is(Blocks.MAGMA_BLOCK)
                || b.is(Blocks.CAMPFIRE)
                || b.is(Blocks.SOUL_CAMPFIRE)
                || b.is(Blocks.CACTUS)
                || b.is(Blocks.POWDER_SNOW)
                || b.is(Blocks.SWEET_BERRY_BUSH)
                || b.is(Blocks.WITHER_ROSE);
    }

    private boolean clear(BlockPos pos) {
        if (!mc.level.hasChunkAt(pos)
                || !mc.level.getWorldBorder().isWithinBounds(pos)
                || mc.level.isOutsideBuildHeight(pos)) return false;
        var state = mc.level.getBlockState(pos);
        return !damaging(state)
                && state.getFluidState().isEmpty()
                && state.getCollisionShape(mc.level, pos).isEmpty();
    }

    private boolean safe(BlockPos pos) {
        if (!clear(pos) || !clear(pos.above())) return false;
        var floor = pos.below();
        var state = mc.level.getBlockState(floor);
        return !damaging(state)
                && state.getFluidState().isEmpty()
                && state.isFaceSturdy(mc.level, floor, Direction.UP);
    }

    /** Can the hot fluid enter an open cell beside the player without flowing uphill? */
    private boolean exposed(BlockPos source, BlockPos feet) {
        var todo = new ArrayDeque<BlockPos>();
        var seen = new HashSet<BlockPos>();
        todo.add(source);
        seen.add(source);
        while (!todo.isEmpty() && seen.size() < 128) {
            var at = todo.removeFirst();
            if (at.getX() == feet.getX()
                    && at.getZ() == feet.getZ()
                    && at.getY() <= feet.getY() + 1) return true;
            for (var side : Direction.values()) {
                if (side == Direction.UP) continue;
                var adj = at.relative(side);
                if (adj.getY() < feet.getY()
                        || adj.distManhattan(source) > 5
                        || !seen.add(adj)
                        || !mc.level.hasChunkAt(adj)) continue;
                var b = mc.level.getBlockState(adj);
                if (b.getFluidState().is(FluidTags.LAVA)
                        || b.getCollisionShape(mc.level, adj).isEmpty()) todo.addLast(adj);
            }
        }
        return false;
    }

    private BlockPos hot() {
        var p = mc.player;
        var feet = p.blockPosition();
        if (p.isInLava()
                || mc.level.getBlockState(feet.below()).is(Blocks.MAGMA_BLOCK) && p.onGround())
            return feet;
        for (var pos : BlockPos.betweenClosed(feet.offset(-2, 0, -2), feet.offset(2, 3, 2))) {
            if (!mc.level.hasChunkAt(pos)) continue;
            var state = mc.level.getBlockState(pos);
            if (state.getFluidState().is(FluidTags.LAVA) && exposed(pos.immutable(), feet))
                return pos.immutable();
            if (state.is(BlockTags.FIRE) && feet.distManhattan(pos) <= 1) return pos.immutable();
        }
        return null;
    }

    boolean check(boolean force) {
        if (!force && travel.clock < next && !mc.player.isInLava()) return false;
        next = travel.clock + 4;
        var source = hot();
        if (source == null) return false;
        danger = source;
        destination = null;
        stable = attempts = 0;
        started = travel.clock;
        return true;
    }

    String source() {
        return danger.toShortString();
    }

    private BlockPos find() {
        var p = mc.player;
        int radius = mc.level.dimensionType().ultraWarm() ? 10 : 6;
        var to =
                EscapePlanner.destination(
                        point(p.blockPosition()),
                        point(danger),
                        point(home),
                        radius,
                        at -> safe(pos(at)),
                        at -> clear(pos(at)));
        return to.map(OreSurvey::pos).orElse(home);
    }

    void release() {
        if (jumping) mc.options.keyJump.setDown(false);
        if (swimming) mc.options.keyUp.setDown(false);
        jumping = swimming = false;
    }

    boolean shortOfAir() {
        return mc.player.isUnderWater()
                && mc.player.getAirSupply() <= Math.min(160, mc.player.getMaxAirSupply() / 2);
    }

    void beginSwim() {
        swimFrom = swimTo = shore = null;
        swimTick = started = travel.clock;
    }

    private BreathRoute.Cell water(TunnelPlanner.Point cell) {
        var at = pos(cell);
        if (!mc.level.hasChunkAt(at)
                || !mc.level.getWorldBorder().isWithinBounds(at)
                || mc.level.isOutsideBuildHeight(at)) return BreathRoute.Cell.BLOCKED;
        var b = mc.level.getBlockState(at);
        if (damaging(b) || !b.getCollisionShape(mc.level, at).isEmpty())
            return BreathRoute.Cell.BLOCKED;
        if (b.getFluidState().is(FluidTags.WATER)) return BreathRoute.Cell.WATER;
        return b.getFluidState().isEmpty() ? BreathRoute.Cell.AIR : BreathRoute.Cell.BLOCKED;
    }

    private BlockPos shore(BlockPos feet) {
        BlockPos best = null;
        double score = Double.MAX_VALUE;
        for (var pos : BlockPos.betweenClosed(feet.offset(-6, -1, -6), feet.offset(6, 2, 6))) {
            if (!safe(pos)) continue;
            double cost = pos.distSqr(feet) + 0.4 * Math.sqrt(pos.distSqr(home));
            if (cost < score) {
                score = cost;
                best = pos.immutable();
            }
        }
        return best == null ? home : best;
    }

    /**
     * Use the same swim-up and forward keys as a player. Do not break a ceiling or place blocks.
     */
    boolean breathe() {
        var p = mc.player;
        release();
        if (travel.clock - started > 400)
            throw TaskFailure.pause("swim_failed", p.blockPosition().toShortString());
        if (!p.isUnderWater()) {
            if (!p.isInWater() && p.onGround()) {
                travel.stop();
                return p.getAirSupply() >= Math.min(200, p.getMaxAirSupply());
            }
            if (shore == null || !shore.equals(home) && !safe(shore))
                shore = shore(p.blockPosition());
            travel.walk(p, shore, 0);
            if (p.isInWater()) {
                mc.options.keyJump.setDown(true);
                jumping = true;
            }
            return false;
        }
        travel.stop();
        var eye = BlockPos.containing(p.getEyePosition());
        if (travel.clock >= swimTick || !eye.equals(swimFrom)) {
            swimFrom = eye;
            swimTo =
                    BreathRoute.next(point(eye), this::water)
                            .map(OreSurvey::pos)
                            .orElse(eye.above());
            swimTick = travel.clock + 5;
        }
        mc.options.keyJump.setDown(true);
        jumping = true;
        if (swimTo.getY() == eye.getY()) {
            Hands.aim(p, net.minecraft.world.phys.Vec3.atCenterOf(swimTo));
            mc.options.keyUp.setDown(true);
            swimming = true;
        }
        return false;
    }

    /** Returns true once an exit remains clear through several fluid updates. */
    boolean escape() {
        var p = mc.player;
        release();
        if (travel.clock - started > 400) throw TaskFailure.pause("escape_failed", source());
        if (p.isInLava() || p.isUnderWater()) {
            mc.options.keyJump.setDown(true);
            jumping = true;
        }
        if (destination == null) destination = find();
        if (!destination.equals(home) && !safe(destination)) {
            destination = null;
            travel.stop();
            return false;
        }
        try {
            if (!travel.walk(p, destination, destination.equals(home) ? 1 : 0)) return false;
        } catch (TaskFailure e) {
            if (!e.key.equals("navigation") || ++attempts >= 2) throw e;
            travel.stop();
            destination = home;
            return false;
        }
        BlockPos nearby = hot();
        if (nearby != null) {
            danger = nearby;
            stable = 0;
            destination = null;
            return false;
        }
        if (p.isOnFire() || p.getAirSupply() < 100 || !p.onGround()) {
            stable = 0;
            return false;
        }
        return ++stable >= 60;
    }
}

package com.example.orepilot.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Short steps use normal key input. Long retreats use a walk-only path to a checked floor. */
final class Footwork {
    private final Minecraft mc;
    private final Travel travel;
    private final ThreatScan scan;
    private boolean moving, sprinting;
    private BlockPos cover, origin;
    private int until;

    Footwork(Minecraft mc, Travel travel, ThreatScan scan) {
        this.mc = mc;
        this.travel = travel;
        this.scan = scan;
    }

    void release() {
        if (sprinting) {
            mc.options.keySprint.setDown(false);
            sprinting = false;
        }
        if (moving) {
            mc.options.keyDown.setDown(false);
            mc.options.keyUp.setDown(false);
            mc.options.keyLeft.setDown(false);
            mc.options.keyRight.setDown(false);
            moving = false;
        }
    }

    void anchor() {
        origin = mc.player.blockPosition().immutable();
    }

    void reset() {
        release();
        cover = null;
    }

    private boolean clear(BlockPos p) {
        var state = mc.level.getBlockState(p);
        return state.getCollisionShape(mc.level, p).isEmpty()
                && state.getFluidState().isEmpty()
                && !state.is(BlockTags.FIRE)
                && !state.is(Blocks.POWDER_SNOW)
                && !state.is(Blocks.SWEET_BERRY_BUSH)
                && !state.is(Blocks.WITHER_ROSE);
    }

    private boolean safe(BlockPos feet) {
        if (!mc.level.hasChunkAt(feet)
                || !mc.level.getWorldBorder().isWithinBounds(feet)
                || mc.level.isOutsideBuildHeight(feet)
                || !clear(feet)
                || !clear(feet.above())) return false;
        return supported(feet);
    }

    private boolean supported(BlockPos feet) {
        var under = feet.below();
        var state = mc.level.getBlockState(under);
        return state.isFaceSturdy(mc.level, under, Direction.UP)
                && state.getFluidState().isEmpty()
                && !state.is(Blocks.MAGMA_BLOCK)
                && !state.is(Blocks.CACTUS)
                && !state.is(Blocks.POWDER_SNOW)
                && !state.is(Blocks.CAMPFIRE)
                && !state.is(Blocks.SOUL_CAMPFIRE);
    }

    // A sturdy wall is a useful backstop. An open drop or exposed lava is not.
    private boolean margin(BlockPos pos) {
        for (var side : Direction.Plane.HORIZONTAL) {
            var adj = pos.relative(side);
            if (!mc.level.hasChunkAt(adj)) return false;
            var sideBlock = mc.level.getBlockState(adj);
            if (!sideBlock.getFluidState().isEmpty()
                    || sideBlock.is(BlockTags.FIRE)
                    || sideBlock.is(Blocks.POWDER_SNOW)
                    || sideBlock.is(Blocks.CACTUS)
                    || sideBlock.is(Blocks.CAMPFIRE)
                    || sideBlock.is(Blocks.SOUL_CAMPFIRE)) return false;
            if (!supported(adj) && !sideBlock.isCollisionShapeFullBlock(mc.level, adj))
                return false;
        }
        return true;
    }

    private boolean clearStep(Vec3 dir) {
        var p = mc.player;
        if (!p.onGround()) return false;
        for (double v : new double[] {0.4, 0.95, 1.45}) {
            var dest = p.position().add(dir.scale(v));
            if (v > 1 && !margin(BlockPos.containing(dest.add(0, 0.15, 0)))) return false;
            if (origin != null
                    && dest.distanceToSqr(Vec3.atCenterOf(origin)) > 100
                    && dest.distanceToSqr(Vec3.atCenterOf(origin))
                            > p.distanceToSqr(Vec3.atCenterOf(origin))) return false;
            for (double sign : new double[] {-0.28, 0.28}) {
                if (!safe(BlockPos.containing(dest.add(-dir.z * sign, 0.15, dir.x * sign))))
                    return false;
            }
        }
        return true;
    }

    boolean step(boolean advance) {
        release();
        var front = mc.player.getLookAngle().multiply(1, 0, 1).normalize();
        if (front.lengthSqr() < 0.5) return false;
        travel.stop();
        if (advance) {
            if (!clearStep(front)) return false;
            mc.options.keyUp.setDown(true);
        } else {
            var right = new Vec3(-front.z, 0, front.x);
            if (clearStep(front.scale(-1))) mc.options.keyDown.setDown(true);
            else if (clearStep(right.subtract(front).normalize())) {
                mc.options.keyRight.setDown(true);
                mc.options.keyDown.setDown(true);
            } else if (clearStep(right.add(front).scale(-1).normalize())) {
                mc.options.keyLeft.setDown(true);
                mc.options.keyDown.setDown(true);
            } else if (clearStep(right)) mc.options.keyRight.setDown(true);
            else if (clearStep(right.scale(-1))) mc.options.keyLeft.setDown(true);
            else return false;
        }
        moving = true;
        return true;
    }

    /** A short sprint gains more ground than backpedalling during a fuse. */
    boolean sprintAway(Mob danger) {
        release();
        var p = mc.player;
        if (!p.onGround() || p.getFoodData().getFoodLevel() <= 6 || p.isInWater()) return false;
        var away = p.position().subtract(danger.position()).multiply(1, 0, 1).normalize();
        if (away.lengthSqr() < 0.5) return false;
        for (double angle :
                new double[] {0, Math.PI / 4, -Math.PI / 4, Math.PI / 2, -Math.PI / 2}) {
            var heading = away.yRot((float) angle);
            if (!clearStep(heading)) continue;
            var ahead = p.position().add(heading.scale(2.1));
            if (!safe(BlockPos.containing(ahead.add(0, 0.15, 0)))) continue;
            if (scan.visible().stream().anyMatch(m -> m != danger && m.distanceToSqr(ahead) < 4))
                continue;
            travel.stop();
            Hands.aim(p, p.getEyePosition().add(heading));
            mc.options.keyUp.setDown(true);
            mc.options.keySprint.setDown(true);
            moving = sprinting = true;
            return true;
        }
        return false;
    }

    boolean cover(Mob source, BlockPos home) {
        release();
        var p = mc.player;
        if (cover == null
                || travel.clock >= until
                || !safe(cover)
                || p.blockPosition().equals(cover)) {
            cover = null;
            double best = -Double.MAX_VALUE;
            var feet = p.blockPosition();
            double initial = p.distanceTo(source);
            for (int x = -6; x <= 6; x++)
                for (int z = -6; z <= 6; z++) {
                    int d = x * x + z * z;
                    if (d < 8 || d > 40 || ((x + z) & 1) != 0) continue;
                    BlockPos dest = feet.offset(x, 0, z);
                    if (!safe(dest) || !margin(dest) || origin != null && dest.distSqr(origin) > 81)
                        continue;
                    var eye = Vec3.atBottomCenterOf(dest).add(0, 1.5, 0);
                    double nearest =
                            scan.visible().stream()
                                    .filter(Mob::isAlive)
                                    .mapToDouble(e -> e.position().distanceTo(eye))
                                    .min()
                                    .orElse(0);
                    if (nearest <= 3) continue;
                    boolean sheltered =
                            mc.level
                                            .clip(
                                                    new ClipContext(
                                                            source.getEyePosition(),
                                                            eye,
                                                            ClipContext.Block.COLLIDER,
                                                            ClipContext.Fluid.NONE,
                                                            p))
                                            .getType()
                                    == HitResult.Type.BLOCK;
                    if (!sheltered && nearest < initial + 1.5) continue;
                    double score =
                            (sheltered ? 30 : 0)
                                    + nearest
                                    - Math.sqrt(dest.distSqr(home)) * 0.42
                                    - Math.sqrt(d) * 0.6;
                    if (score > best) {
                        best = score;
                        cover = dest;
                    }
                }
            until = travel.clock + 60;
        }
        if (cover == null) return false;
        try {
            return !travel.walk(p, cover, 0);
        } catch (TaskFailure e) {
            if (!e.key.equals("navigation")) throw e;
            cover = null;
            travel.stop();
            return false;
        }
    }
}

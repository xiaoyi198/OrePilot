package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.pos;

import com.example.orepilot.OrePilot;
import com.example.orepilot.client.DepotLayout.*;
import com.example.orepilot.client.DepotState.Build;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;

import java.util.*;

/** Every placement has a reachable support face, physical stock, and a persisted cursor. */
final class DepotPlacer {
    private final DepotIO io;
    private final Minecraft mc;
    private final Travel travel;
    private final DepotSite site;
    private final Phase phase;
    private final Build build;
    private int active = -1, sent = -1, before, started, aimed, retries, shiftStart;
    private BlockPos stance;
    private final Set<BlockPos> tried = new HashSet<>();
    private boolean shift, jump;

    DepotPlacer(DepotIO io, DepotSite site, Phase phase, Build build) {
        this.io = io;
        mc = io.mc;
        travel = io.access.travel;
        this.site = site;
        this.phase = phase;
        this.build = build;
    }

    void release() {
        if (shift) mc.options.keyShift.setDown(false);
        if (jump) mc.options.keyJump.setDown(false);
        shift = jump = false;
        aimed = 0;
    }

    private boolean chest(Part part) {
        return part.kind() == Kind.CHEST || part.kind() == Kind.SUPPLY;
    }

    private boolean second(Part part) {
        return part.kind() == Kind.CHEST
                && phase.pairs().stream().anyMatch(pair -> pair.second().equals(part.at()));
    }

    private BlockHitResult face(BlockPos at, Direction side, Vec3 eye) {
        var support = at.relative(side.getOpposite());
        var state = mc.level.getBlockState(support);
        var shape = state.getShape(mc.level, support);
        if (shape.isEmpty() || Terrain.dangerous(state)) return null;
        var bounds = shape.bounds().move(support);
        double reach = Math.min(4.5, mc.player.getBlockReach());
        for (double t : new double[] {0.5, 0.12, 0.88}) {
            Vec3 aim;
            if (side == Direction.UP) {
                aim = new Vec3(support.getX() + 0.5, bounds.maxY - 0.006, support.getZ() + 0.5);
                if (t != 0.5)
                    aim = aim.add(aim.subtract(eye).multiply(1, 0, 1).normalize().scale(t - 0.5));
            } else {
                var mid = bounds.getCenter();
                aim =
                        new Vec3(
                                mid.x + side.getStepX() * (bounds.getXsize() / 2 - 0.004),
                                bounds.minY + t * bounds.getYsize(),
                                mid.z + side.getStepZ() * (bounds.getZsize() / 2 - 0.004));
            }
            if (eye.distanceToSqr(aim) > reach * reach) continue;
            var hit =
                    mc.level.clip(
                            new ClipContext(
                                    eye,
                                    aim,
                                    ClipContext.Block.OUTLINE,
                                    ClipContext.Fluid.NONE,
                                    mc.player));
            if (hit.getType() == HitResult.Type.BLOCK
                    && hit.getBlockPos().equals(support)
                    && hit.getDirection() == side) return hit;
        }
        return null;
    }

    private BlockHitResult hit(Part part, Vec3 eye) {
        var at = pos(part.at());
        if (second(part))
            return face(at, Direction.fromDelta(site.layout.dx(), 0, site.layout.dz()), eye);
        if (chest(part)) {
            var d = site.facing(part);
            Vec3 delta = eye.subtract(Vec3.atCenterOf(at));
            double along = delta.x * d.getStepX() + delta.z * d.getStepZ();
            if (along < Math.abs(delta.x * d.getStepZ() - delta.z * d.getStepX()) + 0.10)
                return null;
        }
        if (part.kind() == Kind.ROOF && mc.level.getBlockState(at.below()).isAir()) {
            for (var d : Direction.Plane.HORIZONTAL) {
                var neighbor = at.relative(d.getOpposite());
                if (!site.layout.inside(OreSurvey.point(neighbor))) continue;
                var h = face(at, d, eye);
                if (h != null) return h;
            }
            return null;
        }
        return face(at, Direction.UP, eye);
    }

    private boolean clear(BlockPos at) {
        var state = mc.level.getBlockState(at);
        return !Terrain.dangerous(state) && state.getCollisionShape(mc.level, at).isEmpty();
    }

    private boolean safe(BlockPos feet) {
        if (!mc.level.hasChunkAt(feet)
                || !mc.level.getWorldBorder().isWithinBounds(feet)
                || !clear(feet)
                || !clear(feet.above())) return false;
        var under = mc.level.getBlockState(feet.below());
        return !Terrain.dangerous(under)
                && under.isFaceSturdy(mc.level, feet.below(), Direction.UP)
                && !under.hasBlockEntity();
    }

    private boolean jumpFor(Part part) {
        return chest(part) && !second(part) && pos(part.at()).getY() > mc.player.getY() + 1.12;
    }

    private BlockPos stand(Part part) {
        var at = pos(part.at());
        var here = mc.player.blockPosition();
        int ground = site.layout.entrance().y();
        BlockPos best = null;
        double cost = Double.MAX_VALUE;
        for (int i = -4; i <= 4; i++)
            for (int j = -4; j <= 4; j++)
                for (int h = 0; h <= 4; h++) {
                    var next = new BlockPos(at.getX() + i, ground + h, at.getZ() + j);
                    if (tried.contains(next)
                            || next.equals(here)
                            || next.equals(at)
                            || next.above().equals(at)
                            || !safe(next)) continue;
                    boolean jumping = chest(part) && !second(part) && at.getY() > next.getY() + 1;
                    if (jumping && !clear(next.above(2))) continue;
                    var eye =
                            Vec3.atBottomCenterOf(next)
                                    .add(0, chest(part) ? jumping ? 2.37 : 1.27 : 1.62, 0);
                    int u =
                            site.layout.u(OreSurvey.point(next))
                                    - phase.lane() * DepotLayout.STRIDE;
                    double score =
                            next.distSqr(here)
                                    + 0.35 * next.distSqr(at)
                                    + (u == 0 || u == 1 ? 0 : 6);
                    if (score >= cost || hit(part, eye) == null) continue;
                    best = next;
                    cost = score;
                }
        return best;
    }

    void tick() {
        if (build.cursor >= phase.parts().size()) return;
        var p = mc.player;
        var part = phase.parts().get(build.cursor);
        var at = pos(part.at());
        var id = part.material(build.palette);
        var item = DepotSite.item(id);
        if (active != build.cursor) {
            release();
            active = build.cursor;
            started = travel.clock;
            sent = -1;
            shiftStart = 0;
            stance = null;
            tried.clear();
            retries = 0;
            OrePilot.LOGGER.debug(
                    "Build {} part {} {} {} from {}",
                    phase.index(),
                    active,
                    at,
                    id,
                    p.blockPosition());
        }
        if (travel.clock - started > 420)
            throw TaskFailure.pause("depot_reach", at.toShortString());
        if (build.placing) {
            release();
            if (sent < 0 && travel.clock - started < 12 || sent >= 0 && travel.clock - sent < 6)
                return;
            if (site.matches(part, build)) {
                if (sent >= 0 && InventoryManager.countItem(p, item) != before - 1) {
                    if (travel.clock - sent < 25) return;
                    throw TaskFailure.pause("depot_exchange");
                }
                build.cursor++;
                build.placing = false;
                io.book.save();
                return;
            }
            if (sent >= 0 && travel.clock - sent < 35) return;
            if (!mc.level.getBlockState(at).isAir()
                    || sent >= 0 && InventoryManager.countItem(p, item) != before)
                throw TaskFailure.pause("depot_changed", at.toShortString());
            if (++retries > 2) throw TaskFailure.pause("depot_reach", at.toShortString());
            build.placing = false;
            io.book.save();
            stance = null;
        }
        if (mc.player.getAbilities().instabuild) throw TaskFailure.pause("depot_survival");
        if (!mc.level.hasChunkAt(at)
                || !mc.level.getBlockState(at).isAir()
                || io.book.forbidden(part.at(), io.depot))
            throw TaskFailure.pause("depot_obstacle", at.toShortString());
        if (!mc.level
                .getEntities(
                        p, new AABB(at), e -> e.isAlive() && !e.isSpectator() && e.isPickable())
                .isEmpty()) return;
        if (stance != null) {
            if (!travel.walk(p, stance, 0)) return;
            stance = null;
            aimed = 0;
            return;
        }
        boolean crouch = chest(part);
        if (!jump && !p.onGround()) return;
        var eye = p.getEyePosition();
        var wouldHit =
                hit(
                        part,
                        crouch && !jump
                                ? new Vec3(
                                        p.getX(),
                                        p.getY() + (jumpFor(part) ? 2.38 : 1.27),
                                        p.getZ())
                                : eye);
        if ((!jump && wouldHit == null) || p.getBoundingBox().intersects(new AABB(at))) {
            release();
            if (p.getDeltaMovement().horizontalDistanceSqr() > 0.005) return;
            tried.add(p.blockPosition());
            stance = stand(part);
            if (stance == null) throw TaskFailure.pause("depot_reach", at.toShortString());
            return;
        }
        travel.stop();
        if (!InventoryManager.select(mc, s -> s.is(item) && RecipeCatalog.basic(s))) return;
        if (crouch) {
            if (!shift) {
                mc.options.keyShift.setDown(true);
                shift = true;
                shiftStart = travel.clock;
                return;
            }
            if (!p.isShiftKeyDown() || travel.clock - shiftStart < 4) return;
            if (!jump && jumpFor(part)) {
                mc.options.keyJump.setDown(true);
                jump = true;
                return;
            }
        }
        var h = hit(part, p.getEyePosition());
        if (h == null) {
            if (jump && travel.clock - shiftStart < 18) return;
            release();
            return;
        }
        Hands.aim(p, h.getLocation());
        if (aimed++ == 0) return;
        if (crouch && !second(part) && p.getDirection().getOpposite() != site.facing(part)) {
            release();
            return;
        }
        before = InventoryManager.countItem(p, item);
        build.placing = true;
        io.book.save();
        sent = travel.clock;
        Hands.interact(mc, h);
    }
}

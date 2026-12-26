package com.example.orepilot.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Aim at a reachable face. No interaction through walls, no artificial reach. */
final class Hands {
    static BlockHitResult hit(LocalPlayer player, BlockPos target, boolean topOnly) {
        Vec3 eye = player.getEyePosition();
        double reach = Math.min(player.getBlockReach(), 4.5);
        if (eye.distanceToSqr(Vec3.atCenterOf(target)) > (reach + 1) * (reach + 1)) return null;
        for (Direction side : Direction.values()) {
            if (topOnly && side != Direction.UP) continue;
            Vec3 aim = Vec3.atCenterOf(target).relative(side, 0.42);
            if (topOnly) {
                // The far side of a recessed floor is visible from the lip of a shallow pool.
                var shape = player.level().getBlockState(target).getShape(player.level(), target);
                if (shape.isEmpty()) return null;
                aim = new Vec3(aim.x, target.getY() + shape.max(Direction.Axis.Y) - 0.02, aim.z);
                Vec3 delta = aim.subtract(eye).multiply(1, 0, 1);
                if (delta.lengthSqr() > 1.4) aim = aim.add(delta.normalize().scale(0.36));
            }
            var result =
                    player.level()
                            .clip(
                                    new ClipContext(
                                            eye,
                                            aim,
                                            ClipContext.Block.OUTLINE,
                                            ClipContext.Fluid.NONE,
                                            player));
            if (result.getType() == HitResult.Type.BLOCK
                    && result.getBlockPos().equals(target)
                    && (!topOnly || result.getDirection() == Direction.UP)
                    && eye.distanceToSqr(result.getLocation()) <= reach * reach) return result;
        }
        return null;
    }

    static void aim(LocalPlayer player, Vec3 at) {
        Vec3 d = at.subtract(player.getEyePosition());
        float yaw = (float) Math.toDegrees(Math.atan2(d.z, d.x)) - 90;
        player.setYRot(player.getYRot() + Mth.wrapDegrees(yaw - player.getYRot()));
        player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
    }

    static void interact(Minecraft mc, BlockHitResult hit) {
        aim(mc.player, hit.getLocation());
        var result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
        if (result.shouldSwing()) mc.player.swing(InteractionHand.MAIN_HAND);
    }

    private Hands() {}
}

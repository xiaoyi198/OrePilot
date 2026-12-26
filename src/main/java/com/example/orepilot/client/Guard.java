package com.example.orepilot.client;

import static com.example.orepilot.client.CombatPlan.*;

import com.example.orepilot.OrePilot;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * A defensive controller for visible hostile mobs. Owns its held inputs and releases them on every
 * exit.
 */
final class Guard {
    private final Minecraft mc;
    private final Travel travel;
    private final DefenseGear gear;
    final ThreatScan scan;
    private final Footwork feet;
    private boolean blocking, drawing;
    private int drawStart, readyAt, lastSwing, blockUntil, attackEnd, swapDelay;
    private Move current;
    private int locked, counterUntil;
    private int kiting;
    private int incomingUntil;
    private Vec3 incomingAim;

    boolean projectileDanger() {
        return gear.hasShield() && scan.incoming() != null;
    }

    boolean coverIncoming() {
        if (!gear.hasShield()) return false;
        var incoming = scan.incoming();
        if (incoming != null) {
            incomingAim = incoming.position();
            incomingUntil = travel.clock + 8;
        }
        if (travel.clock >= incomingUntil || incomingAim == null) return false;
        feet.release();
        cancelDraw();
        detail = Component.translatable("defense.orepilot.projectile");
        return shield(incomingAim);
    }

    boolean reengage(Mob mob) {
        return scan.regrouped(mob)
                && (!gear.melee(mob, closeAlly(mob), false).isEmpty()
                        || mc.player.distanceToSqr(mob) > 25 && !gear.bow().isEmpty());
    }

    void beginEncounter() {
        feet.anchor();
        counterUntil = kiting = 0;
    }

    /** A short, shielded fallback can funnel a small melee pack into sword reach. */
    boolean counter(Mob target, int retreatAge) {
        if (retreatAge < 12
                || !gear.hasShield()
                || !scan.meleePack()
                || gear.melee(target, closeAlly(target), true).isEmpty()) return false;
        counterUntil = travel.clock + 160;
        return true;
    }

    int swings, shots, blocks;
    Component detail = Component.empty();

    Guard(Minecraft mc, Travel travel, MaterialOrder order) {
        this.mc = mc;
        this.travel = travel;
        gear = new DefenseGear(mc, order);
        scan = new ThreatScan(mc, travel);
        feet = new Footwork(mc, travel, scan);
    }

    boolean prepare() {
        return gear.prepareShield(travel.clock);
    }

    boolean equipArmor() {
        return gear.wearArmor(travel.clock);
    }

    private void dropShield() {
        if (!blocking) return;
        mc.options.keyUse.setDown(false);
        blocking = false;
        if (mc.player != null
                && mc.gameMode != null
                && mc.player.isUsingItem()
                && mc.player.getUsedItemHand() == InteractionHand.OFF_HAND)
            mc.gameMode.releaseUsingItem(mc.player);
    }

    private void cancelDraw() {
        if (!drawing) return;
        drawing = false;
        mc.options.keyUse.setDown(false);
        if (mc.player != null && mc.player.isUsingItem() && mc.player.getUseItem().is(Items.BOW)) {
            // As when a player scrolls away from the bow, changing slots cancels the
            // draw without a release shot. The vanilla client sends the slot change.
            var inv = mc.player.getInventory();
            inv.selected = (inv.selected + 1) % 9;
            mc.player.stopUsingItem();
            swapDelay = travel.clock + 2;
        }
    }

    void release() {
        feet.reset();
        dropShield();
        cancelDraw();
        current = null;
        locked = 0;
        incomingAim = null;
    }

    private void announce(Move move, Mob mob) {
        if (move != current || locked != mob.getId()) {
            OrePilot.LOGGER.debug(
                    "Defense {} vs {} at {} m",
                    move,
                    mob.getType(),
                    Math.round(mc.player.distanceTo(mob)));
            detail =
                    Component.translatable(
                            "defense.orepilot." + move.name().toLowerCase(Locale.ROOT),
                            mob.getName());
            locked = mob.getId();
            current = move;
        }
    }

    private boolean shield(Vec3 direction) {
        var p = mc.player;
        if (!gear.hasShield() || travel.clock < swapDelay) return false;
        travel.stop();
        Hands.aim(p, direction);
        if (blocking && p.isUsingItem()) return true;
        if (p.isUsingItem() || !mc.gameMode.useItem(p, InteractionHand.OFF_HAND).consumesAction())
            return false;
        blocking = true;
        blocks++;
        mc.options.keyUse.setDown(true);
        return true;
    }

    private boolean closeAlly(Mob mob) {
        return !mc.level
                .getEntitiesOfClass(
                        LivingEntity.class,
                        mob.getBoundingBox().inflate(1.2, 0.3, 1.2),
                        e ->
                                e != mc.player
                                        && e != mob
                                        && e.isAlive()
                                        && !(e instanceof Mob m && scan.hostile(m)))
                .isEmpty();
    }

    private boolean clearShot(Mob mob, Vec3 aim) {
        var p = mc.player;
        Vec3 eye = p.getEyePosition().add(0, -0.1, 0);
        var box = new AABB(eye, aim).inflate(0.65);
        var others =
                mc.level.getEntitiesOfClass(
                        LivingEntity.class,
                        box,
                        e -> e != mob && e != p && e.isAlive() && !e.isSpectator());
        Vec3 prev = eye;
        double fall = arc(eye.distanceTo(aim));
        for (int i = 1; i <= 6; i++) {
            double f = i / 6.0;
            Vec3 next = eye.lerp(aim, f).add(0, -fall * f * f, 0);
            if (mc.level
                            .clip(
                                    new ClipContext(
                                            prev,
                                            next,
                                            ClipContext.Block.COLLIDER,
                                            ClipContext.Fluid.NONE,
                                            p))
                            .getType()
                    != HitResult.Type.MISS) return false;
            for (var e : others) {
                var margin = e.getBoundingBox().inflate(0.45);
                if (margin.contains(prev) || margin.clip(prev, next).isPresent()) return false;
            }
            prev = next;
        }
        return p.hasLineOfSight(mob);
    }

    private boolean shoot(Mob mob) {
        if (mob instanceof EnderMan || !scan.hostile(mob)) return false;
        var p = mc.player;
        travel.stop();
        dropShield();
        if (travel.clock < readyAt || travel.clock < swapDelay) return true;
        var bow = gear.bow();
        if (bow.isEmpty()) {
            cancelDraw();
            return false;
        }
        if (!gear.select(bow)) return true;
        var center = mob.getBoundingBox().getCenter();
        double distance = p.getEyePosition().distanceTo(center);
        if (distance > 22) return false;
        var lead = mob.getDeltaMovement().multiply(1, 0, 1).scale(Math.min(5, distance / 3.0));
        var aim =
                center.add(0, arc(distance) + 0.1, 0)
                        .add(lead.lengthSqr() <= 0.9 ? lead : Vec3.ZERO);
        if (!clearShot(mob, aim)) {
            cancelDraw();
            return false;
        }
        Hands.aim(p, aim);
        // Backpedal while drawing when a creeper closes. A short distance
        // hysteresis prevents repeatedly cancelling the shot at the kite boundary.
        if (mob instanceof Creeper && distance <= 7) feet.step(false);
        if (!drawing) {
            if (p.isUsingItem()
                    || !mc.gameMode.useItem(p, InteractionHand.MAIN_HAND).consumesAction())
                return false;
            drawing = true;
            drawStart = travel.clock;
            mc.options.keyUse.setDown(true);
        } else if (!p.isUsingItem()
                || !p.getUseItem().is(Items.BOW)
                || travel.clock - drawStart > 44) {
            cancelDraw();
            return false;
        } else if (p.getTicksUsingItem() >= 20 && travel.clock - drawStart >= 20
                || mob instanceof Creeper && distance <= 5.7 && p.getTicksUsingItem() >= 15) {
            mc.options.keyUse.setDown(false);
            mc.gameMode.releaseUsingItem(p);
            drawing = false;
            shots++;
            readyAt = travel.clock + 7;
        }
        return true;
    }

    /** Returns false if this engagement should switch to the retreat state. */
    boolean defend(Mob mob, BlockPos home, boolean retreating, boolean low) {
        feet.release();
        var p = mc.player;
        if (!scan.hostile(mob) || !p.hasLineOfSight(mob)) {
            release();
            return true;
        }
        if (travel.clock < swapDelay || prepare()) return true;
        if (!retreating) scan.engaged(mob);
        double distance = p.distanceTo(mob);
        boolean explosive = mob instanceof Creeper;
        boolean priming = ThreatScan.priming(mob);
        var aim = mob.getBoundingBox().getCenter();
        var arrow = scan.incoming();
        if (arrow != null && !priming && !drawing && gear.hasShield())
            blockUntil = travel.clock + 6;
        var weapon = gear.melee(mob, distance <= 4.5 && closeAlly(mob), scan.close > 1);
        boolean reachable = distance <= 3.25 && p.canReach(mob, 0);
        boolean ranged = ThreatScan.ranged(mob);
        boolean charged = p.getAttackStrengthScale(0.5f) >= 0.97f && travel.clock - lastSwing >= 8;
        boolean stand = travel.clock < counterUntil && gear.hasShield() && scan.meleePack();
        var threat =
                new Danger(
                        distance,
                        explosive,
                        priming,
                        ranged,
                        ThreatScan.boss(mob),
                        reachable,
                        blockUntil > travel.clock,
                        stand ? Math.min(3, scan.close) : scan.close);
        var arsenal =
                new Ready(
                        !weapon.isEmpty(),
                        gear.hasShield(),
                        !gear.bow().isEmpty(),
                        charged,
                        low,
                        retreating);
        Move decision = decide(threat, arsenal);
        if (!retreating && !low && !priming && scan.close < 2) {
            if (explosive && decision == Move.KITE && !drawing) kiting = mob.getId();
            if (kiting == mob.getId() && decision == Move.SHOOT && distance < 6.2)
                decision = Move.KITE;
            if (distance >= 6.2) kiting = 0;
            if (drawing && distance >= (ranged ? 3.65 : explosive ? 3.8 : 4.8))
                decision = Move.SHOOT;
        }
        if (decision != Move.SHOOT || locked != mob.getId()) cancelDraw();
        if (decision != Move.BLOCK && decision != Move.KITE && decision != Move.FLEE) dropShield();
        announce(decision, mob);
        switch (decision) {
            case FLEE -> {
                if (!retreating) return false;
                if (distance < 3.5
                        && !priming
                        && !ranged
                        && (low || weapon.isEmpty())
                        && feet.sprintAway(mob)) {
                    dropShield();
                    return true;
                }
                if (priming || distance < 3.5 || arrow != null) {
                    Hands.aim(p, aim);
                    boolean raised = shield(aim);
                    if (feet.step(false) || raised) return true;
                }
                dropShield();
                if (feet.cover(mob, home)) return true;
                if (ranged && gear.hasShield()) return shield(aim);
                return false;
            }
            case KITE, BLOCK -> {
                travel.stop();
                if (mob instanceof Creeper c
                        && (c.getSwelling(1) < 0.62F || distance > 5.6 && !c.isPowered())) {
                    // Avoid leading a blast back into the work area. When the fuse
                    // is already short, leave time to face it and raise the shield.
                    if (feet.sprintAway(c)) {
                        dropShield();
                        return true;
                    }
                    Hands.aim(p, aim);
                    if (feet.step(false)) {
                        dropShield();
                        return true;
                    }
                }
                var face = arrow != null && !priming ? arrow.position() : aim;
                Hands.aim(p, face);
                boolean raised = shield(face);
                if (explosive || decision == Move.KITE || distance < 1.6 && !charged) {
                    if (!feet.step(false) && !raised) return false;
                }
                return true;
            }
            case SHOOT -> {
                return shoot(mob);
            }
            case APPROACH -> {
                if (!gear.select(weapon)) return true;
                Hands.aim(p, aim);
                if (!p.onGround()) return true;
                if (distance < 4.2 && feet.step(true)) return true;
                if (ranged && !gear.hasShield()) return false;
                if (distance > 3.2 && (!ranged || !gear.hasShield()) && !mob.isAggressive()) {
                    // Let melee mobs come into reach. Never path out over an unseen drop.
                    travel.stop();
                    return true;
                }
                return feet.step(true) || !ranged;
            }
            case SWING, HOLD -> {
                travel.stop();
                if (!gear.select(weapon)) return true;
                Hands.aim(p, aim);
                if (decision == Move.SWING
                        && p.getAttackStrengthScale(0.5f) >= 0.97f
                        && !p.isUsingItem()
                        && p.canReach(mob, 0)
                        && mc.crosshairPickEntity == mob
                        && scan.hostile(mob)) {
                    mc.gameMode.attack(p, mob);
                    p.swing(InteractionHand.MAIN_HAND);
                    lastSwing = travel.clock;
                    attackEnd = lastSwing + 5;
                    swings++;
                } else if (decision == Move.HOLD
                        && travel.clock > attackEnd
                        && !reachable
                        && distance > 1.5) feet.step(true);
                return true;
            }
        }
        return false;
    }
}

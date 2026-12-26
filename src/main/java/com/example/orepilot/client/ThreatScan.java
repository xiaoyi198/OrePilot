package com.example.orepilot.client;

import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.*;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Fireball;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownPotion;

import java.util.Comparator;
import java.util.List;

/**
 * Only visible hostile mobs can become targets. A projectile is a reason to block, never to attack
 * its owner.
 */
final class ThreatScan {
    private final Minecraft mc;
    private final Travel travel;
    private List<Mob> visible = List.of();
    private int next, keepUntil;
    private Mob engaged;
    private Mob target;
    private int checkedProjectile = -1;
    private Projectile incoming;
    int close;

    ThreatScan(Minecraft mc, Travel travel) {
        this.mc = mc;
        this.travel = travel;
    }

    boolean hostile(Mob mob) {
        var p = mc.player;
        if (mob == null
                || !mob.isAlive()
                || mob.isRemoved()
                || mob.isAlliedTo(p)
                || !(mob instanceof Enemy)
                || mob.isNoAi() && mob.isInvulnerable()) return false;
        if (mob instanceof EnderMan ender) return ender.isCreepy();
        if (mob instanceof NeutralMob || mob instanceof Piglin || mob instanceof Spider)
            return mob.isAggressive() || mob.getTarget() == p || p.getLastHurtByMob() == mob;
        return true;
    }

    static boolean boss(Mob mob) {
        return mob instanceof Warden
                || mob instanceof EnderDragon
                || mob instanceof WitherBoss
                || mob.getMaxHealth() >= 150;
    }

    static boolean ranged(Mob mob) {
        return mob instanceof RangedAttackMob
                || mob instanceof Blaze
                || mob instanceof Ghast
                || mob instanceof Guardian
                || mob instanceof Shulker
                || mob instanceof Witch;
    }

    static boolean priming(Mob mob) {
        return mob instanceof Creeper c
                && (c.getSwellDir() > 0 || c.isIgnited() || c.getSwelling(1) > 0.02F);
    }

    Mob nearest() {
        var p = mc.player;
        if (travel.clock >= next
                || target != null && (!hostile(target) || !p.hasLineOfSight(target))) {
            next = travel.clock + 3;
            double range = OrePilotConfig.HOSTILE_RADIUS.get();
            double release = Math.max(range, Math.min(22, range + 9));
            if (travel.clock > keepUntil || !hostile(engaged)) engaged = null;
            visible =
                    mc.level.getEntitiesOfClass(
                            Mob.class,
                            p.getBoundingBox().inflate(release),
                            m ->
                                    hostile(m)
                                            && (m.distanceToSqr(p) <= range * range
                                                    || m == engaged
                                                            && m.distanceToSqr(p)
                                                                    <= release * release)
                                            && p.hasLineOfSight(m));
            close = (int) visible.stream().filter(m -> p.distanceToSqr(m) < 20.25).count();
            target =
                    visible.stream()
                            .max(
                                    Comparator.comparingDouble(
                                            m ->
                                                    CombatPlan.score(
                                                            p.distanceTo(m),
                                                            m instanceof Creeper,
                                                            priming(m),
                                                            ranged(m),
                                                            boss(m),
                                                            m.isAggressive()
                                                                    || p.getLastHurtByMob() == m)))
                            .orElse(null);
        }
        return target;
    }

    void engaged(Mob mob) {
        engaged = mob;
        keepUntil = travel.clock + 80;
    }

    boolean regrouped(Mob mob) {
        return close <= 2
                && visible.size() <= 6
                && !boss(mob)
                && !(mob instanceof Creeper)
                && visible.stream().noneMatch(ThreatScan::priming);
    }

    boolean meleePack() {
        return close >= 2
                && visible.size() <= 6
                && visible.stream().noneMatch(m -> m instanceof Creeper || boss(m) || ranged(m));
    }

    List<Mob> visible() {
        return visible;
    }

    Projectile incoming() {
        if (checkedProjectile == travel.clock) return incoming;
        checkedProjectile = travel.clock;
        var p = mc.player;
        var box = p.getBoundingBox().inflate(0.5);
        return incoming =
                mc
                        .level
                        .getEntitiesOfClass(
                                Projectile.class,
                                p.getBoundingBox().inflate(18),
                                e -> {
                                    if (!(e instanceof AbstractArrow
                                                    || e instanceof Fireball
                                                    || e instanceof ThrownPotion)
                                            || !e.isAlive()
                                            || e.getOwner() == p
                                            || e.getDeltaMovement().lengthSqr() < 0.04)
                                        return false;
                                    return box.clip(
                                                            e.position(),
                                                            e.position()
                                                                    .add(
                                                                            e.getDeltaMovement()
                                                                                    .scale(11)))
                                                    .isPresent()
                                            && p.hasLineOfSight(e);
                                })
                        .stream()
                        .min(Comparator.comparingDouble(p::distanceToSqr))
                        .orElse(null);
    }
}

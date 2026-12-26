package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.*;

import com.example.orepilot.client.MaterialPlanner.Source;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.*;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/** Count real pickups after closing each interaction, including any seed put back in the soil. */
final class LocalHarvest {
    private static final int RADIUS = 18;
    private final FieldActions a;
    private final MaterialOrder order;
    private final String id;
    private final Source route;
    private final Minecraft mc;
    private final BlockPos origin;
    private final Grove grove;
    private final Conversion conversion;
    private final Set<UUID> avoided = new HashSet<>();
    private final Item required;
    private final List<BlockPos> sites = new ArrayList<>();
    private Iterator<BlockPos> scan;
    private BlockPos site;
    private int cooldown, attempts, best = Integer.MAX_VALUE, start;
    private boolean smokeNeeded;
    private Entity target;
    private int began;
    private boolean near;
    private int acted, settle;
    private int waterTaken;
    private BlockPos refill;

    LocalHarvest(Minecraft mc, Travel travel, RunPlan plan, String material) {
        this.mc = mc;
        this.id = material;
        order = plan.order();
        route = order.plan.sources().get(id);
        a = new FieldActions(mc, travel, plan.home(), Targets.expand(plan.profile().oreBlacklist));
        if (route.method() != Acquisition.FARM
                || !id.contains("wheat") && !id.contains("beetroot")
                || id.equals("minecraft:wheat")
                        && InventoryManager.countItem(mc.player, Items.WHEAT_SEEDS) > 0
                || id.equals("minecraft:beetroot")
                        && InventoryManager.countItem(mc.player, Items.BEETROOT_SEEDS) > 0)
            a.expected = id;
        origin = pos(order.origin);
        String input = route.method().consumes(id);
        required =
                input == null
                        ? null
                        : ForgeRegistries.ITEMS.getValue(Targets.id(input).orElseThrow());
        if (route.method() == Acquisition.FARM || route.method() == Acquisition.TIMBER) {
            var kind =
                    route.method() == Acquisition.FARM
                            ? FieldSpec.Kind.FARM
                            : FieldSpec.Kind.TIMBER;
            if (order.planting == null)
                order.planting =
                        new FieldTask(
                                new FieldSpec(
                                        kind,
                                        order.origin,
                                        0,
                                        1,
                                        RADIUS,
                                        65536,
                                        "",
                                        null,
                                        null,
                                        true));
            grove = new Grove(a, order.planting, route.blocks());
        } else grove = null;
        conversion =
                route.method() == Acquisition.CONVERT
                        ? new Conversion(a, order, id, required)
                        : null;
        start = travel.clock;
    }

    static Component label(Source source) {
        return source.method() == Acquisition.MINE
                ? MiningJob.label(source.harvest())
                : Component.translatable(
                        "acquire.orepilot." + source.method().name().toLowerCase(Locale.ROOT));
    }

    boolean tick() {
        if (a.travel.clock < cooldown || !a.ready()) return false;
        if (settle > 0) {
            settle--;
            return false;
        }
        if (!near) {
            // Stay in the marked work area between two local ingredients.
            if (!inside(mc.player.blockPosition()) && !a.travel.walk(mc.player, origin, 3))
                return false;
            near = true;
        }
        if (refill != null) {
            if (!waterSource(refill)) {
                if (a.travel.clock - waterTaken > 60) throw TaskFailure.pause("water_dry");
                return false;
            }
            refill = null;
        }
        var inventory = RecipeCatalog.inventory(mc);
        int missing = order.missing(id, inventory);
        if (missing <= 0 && (grove == null || !grove.inProgress()) && order.conversion == null) {
            if (order.planting != null) acted = order.planting.changed;
            order.planting = null;
            order.activeLocal = null;
            a.reset();
            return true;
        }
        if (missing < best) {
            best = missing;
            attempts = 0;
            start = a.travel.clock;
        }
        if (a.travel.clock - start > 1800 || attempts >= 4)
            throw TaskFailure.pause("yield", SourceGuide.label(id));
        if (required != null
                && order.conversion == null
                && inventory.getOrDefault(RecipeCatalog.id(required.getDefaultInstance()), 0)
                        <= Math.max(
                                0,
                                order.reserved.getOrDefault(
                                                RecipeCatalog.id(required.getDefaultInstance()), 0)
                                        - order.delivered.getOrDefault(
                                                RecipeCatalog.id(required.getDefaultInstance()),
                                                0)))
            throw TaskFailure.pause("missing_item", required.getDescription());
        if (grove != null) {
            if (grove.tick()) throw TaskFailure.pause("local", SourceGuide.label(id));
            return false;
        }
        if (conversion != null) {
            conversion.tick();
            return false;
        }
        switch (route.method()) {
            case MILK, SHEAR, STEW, PICKUP -> entity();
            case HIVE, BERRY, WATER -> block();
            default -> throw new IllegalStateException(id);
        }
        return false;
    }

    int count() {
        return grove != null
                ? order.planting == null ? acted : order.planting.changed
                : acted + a.completed;
    }

    void interrupt() {
        a.reset();
    }

    void release() {
        a.release();
    }

    private boolean acceptable(Entity e) {
        if (!e.isAlive() || avoided.contains(e.getUUID()) || e.hasCustomName() || e.isPassenger())
            return false;
        if (route.method() == Acquisition.PICKUP)
            return e instanceof ItemEntity drop
                    && drop.getItem().is(Items.EGG)
                    && RecipeCatalog.basic(drop.getItem())
                    && !e.isInLava()
                    && !e.isInWater()
                    && !drop.hasPickUpDelay();
        if (!(e instanceof Animal animal) || animal.isBaby()) return false;
        return switch (route.method()) {
            case MILK ->
                    e.getType() == net.minecraft.world.entity.EntityType.COW
                            || e instanceof MushroomCow;
            case STEW ->
                    e instanceof MushroomCow cow
                            && cow.getVariant() == MushroomCow.MushroomType.RED;
            case SHEAR ->
                    e instanceof Sheep sheep
                            && sheep.readyForShearing()
                            && id.equals("minecraft:" + sheep.getColor().getName() + "_wool");
            default -> false;
        };
    }

    private boolean equip(Item item) {
        if (item == null) return true;
        return InventoryManager.select(
                mc,
                s ->
                        s.is(item)
                                && (item == Items.SHEARS
                                        ? s.getMaxDamage() - s.getDamageValue() > 1
                                        : RecipeCatalog.basic(s)));
    }

    private void entity() {
        var player = mc.player;
        if (target == null || !acceptable(target) || !inside(target.blockPosition())) {
            target =
                    mc
                            .level
                            .getEntitiesOfClass(
                                    Entity.class,
                                    new AABB(origin).inflate(RADIUS, 5, RADIUS),
                                    e -> acceptable(e) && inside(e.blockPosition()))
                            .stream()
                            .min(Comparator.comparingDouble(player::distanceToSqr))
                            .orElseThrow(() -> TaskFailure.pause("local", SourceGuide.label(id)));
            began = a.travel.clock;
        }
        if (a.travel.clock - began > 200) {
            avoided.add(target.getUUID());
            target = null;
            a.reset();
            return;
        }
        if (route.method() == Acquisition.PICKUP) {
            if (a.walkable(target.blockPosition()))
                a.travel.walk(player, target.blockPosition(), 0);
            else {
                avoided.add(target.getUUID());
                target = null;
            }
            return;
        }
        if (player.distanceToSqr(target) > 6.25
                || !player.canReach(target, 0)
                || !player.hasLineOfSight(target)) {
            a.travel.walk(player, target.blockPosition(), 1);
            return;
        }
        a.travel.stop();
        if (!equip(required == null ? Items.SHEARS : required)) return;
        Hands.aim(player, target.getBoundingBox().getCenter());
        if (mc.crosshairPickEntity != target || !acceptable(target)) return;
        var result = mc.gameMode.interact(player, target, InteractionHand.MAIN_HAND);
        if (result.shouldSwing()) player.swing(InteractionHand.MAIN_HAND);
        if (route.method() == Acquisition.SHEAR) {
            if (result.consumesAction()) avoided.add(target.getUUID());
            a.collect(target.blockPosition());
        }
        target = null;
        acted++;
        attempts++;
        cooldown = a.travel.clock + 14;
    }

    private boolean inside(BlockPos at) {
        return Math.abs(at.getY() - origin.getY()) <= 5 && at.distSqr(origin) <= RADIUS * RADIUS;
    }

    private boolean waterSource(BlockPos p) {
        var state = mc.level.getBlockState(p);
        return state.is(Blocks.WATER) && state.getFluidState().isSource();
    }

    private boolean matches(BlockPos p) {
        if (!inside(p) || !a.permitted(p)) return false;
        var state = mc.level.getBlockState(p);
        if (route.method() == Acquisition.WATER) {
            if (!waterSource(p)
                    || !mc.level.getBlockState(p.above()).isAir()
                    || !mc.level
                            .getBlockState(p.below())
                            .isFaceSturdy(mc.level, p.below(), Direction.UP)) return false;
            int n = 0;
            for (var side : Direction.Plane.HORIZONTAL) if (waterSource(p.relative(side))) n++;
            return n >= 2;
        }
        if (route.method() == Acquisition.HIVE) {
            if (!(state.is(Blocks.BEE_NEST) || state.is(Blocks.BEEHIVE))
                    || state.getValue(BeehiveBlock.HONEY_LEVEL) < BeehiveBlock.MAX_HONEY_LEVELS)
                return false;
            if (CampfireBlock.isSmokeyPos(mc.level, p)) return true;
            smokeNeeded = true;
            return false;
        }
        return id.endsWith("sweet_berries")
                ? state.is(Blocks.SWEET_BERRY_BUSH) && state.getValue(SweetBerryBushBlock.AGE) == 3
                : CaveVines.hasGlowBerries(state);
    }

    private void block() {
        var player = mc.player;
        if (site == null || !matches(site)) {
            if (scan == null)
                scan =
                        BlockPos.betweenClosed(
                                        origin.offset(-RADIUS, -5, -RADIUS),
                                        origin.offset(RADIUS, 5, RADIUS))
                                .iterator();
            if (scan.hasNext()) {
                for (int i = 0; i < 1050 && scan.hasNext(); i++) {
                    var next = scan.next();
                    if (matches(next)) sites.add(next.immutable());
                }
                return;
            }
            sites.removeIf(p -> !matches(p));
            site =
                    sites.stream()
                            .min(Comparator.comparingDouble(p -> p.distSqr(player.blockPosition())))
                            .orElse(null);
            if (site == null && acted > 0) throw TaskFailure.pause("yield", SourceGuide.label(id));
            if (site == null)
                throw TaskFailure.pause(
                        smokeNeeded
                                ? "smoke"
                                : route.method() == Acquisition.WATER ? "pool" : "local",
                        SourceGuide.label(id));
            if (route.method() != Acquisition.WATER) sites.remove(site);
            a.reset();
        }
        a.focus(site);
        if (route.method() == Acquisition.WATER) {
            water();
            return;
        }
        // Drops from honeycombs and berries can land on a non-walkable block.
        // Move alongside it before interacting rather than stepping into thorns or fire.
        if ((required == null && route.method() == Acquisition.HIVE
                        || route.method() == Acquisition.BERRY)
                && site.atY(player.getBlockY()).distSqr(player.blockPosition()) > 1) {
            BlockPos exact = null;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                var at = site.relative(side).atY(player.getBlockY());
                if (!a.walkable(at)) continue;
                if (exact == null
                        || at.distSqr(player.blockPosition())
                                < exact.distSqr(player.blockPosition())) exact = at;
            }
            if (exact != null && !a.travel.walk(player, exact, 0)) return;
        }
        var hit = a.aim(site, false);
        if (hit == null) return;
        if (route.method() == Acquisition.HIVE
                && !equip(required == null ? Items.SHEARS : required)) return;
        if (route.method() == Acquisition.BERRY) {
            if (!InventoryManager.select(
                    mc,
                    s ->
                            s.isEmpty()
                                    || s.is(Items.STICK)
                                    || s.is(Items.COBBLESTONE)
                                    || s.is(Items.DIRT)
                                    || s.is(Items.WHEAT_SEEDS)
                                    || s.is(Items.IRON_PICKAXE))) return;
        }
        if (!(mc.hitResult instanceof BlockHitResult real)
                || real.getType() != HitResult.Type.BLOCK
                || !site.equals(real.getBlockPos())
                || !matches(site)) return;
        Hands.interact(mc, hit);
        a.collect(site);
        settle = 6;
        cooldown = a.travel.clock + 13;
        acted++;
        attempts++;
    }

    private void water() {
        var p = mc.player;
        var eye = p.getEyePosition();
        var at = Vec3.atCenterOf(site);
        var hit =
                mc.level.clip(
                        new ClipContext(
                                eye,
                                at,
                                ClipContext.Block.OUTLINE,
                                ClipContext.Fluid.SOURCE_ONLY,
                                p));
        if (!hit.getBlockPos().equals(site)
                || hit.getType() != HitResult.Type.BLOCK
                || eye.distanceToSqr(hit.getLocation())
                        > Math.pow(Math.min(4.5, p.getBlockReach()), 2)) {
            if (site.distSqr(p.blockPosition()) <= 5) {
                sites.remove(site);
                site = null;
                return;
            }
            a.travel.walk(p, site.above(), 2);
            return;
        }
        a.travel.stop();
        if (!equip(Items.BUCKET)) return;
        Hands.aim(p, at);
        if (!matches(site)) return;
        mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
        waterTaken = a.travel.clock;
        refill = site;
        cooldown = a.travel.clock + 16;
        attempts++;
        acted++;
    }
}

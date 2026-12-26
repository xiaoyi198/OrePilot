package com.example.orepilot.client;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.*;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Comparator;
import java.util.stream.StreamSupport;

/**
 * Confine work to a single previously empty cell. Never process logs or pumpkins found in builds.
 */
final class Conversion {
    static final class Step {
        final BlockPos cell;
        final int before;
        boolean confirmed, cut;

        Step(BlockPos cell, int before) {
            this.cell = cell.immutable();
            this.before = before;
        }
    }

    private final FieldActions a;
    private final MaterialOrder order;
    private final Item input;
    private final Block raw, output;
    private final boolean powder;
    private int wait, actions, since;

    Conversion(FieldActions actions, MaterialOrder order, String id, Item resource) {
        this.a = actions;
        this.order = order;
        input = resource;
        raw = ((BlockItem) resource).getBlock();
        output =
                ((BlockItem) ForgeRegistries.ITEMS.getValue(Targets.id(id).orElseThrow()))
                        .getBlock();
        powder = id.endsWith("_concrete");
    }

    // A contained one-block pocket is safe when opening it cannot send water into a building.
    static boolean curingCell(FieldActions a, BlockPos p) {
        if (!a.permitted(p)
                || !a.available(p.below())
                || !a.mc.level.getBlockState(p.above()).isAir()
                || !a.mc.level
                        .getBlockState(p.below())
                        .isFaceSturdy(a.mc.level, p.below(), Direction.UP)) return false;
        boolean water = false;
        for (var side : Direction.Plane.HORIZONTAL) {
            var at = p.relative(side);
            if (!a.available(at)) return false;
            var n = a.mc.level.getBlockState(at);
            if (n.is(Blocks.WATER) && n.getFluidState().isSource()) {
                water = true;
                continue;
            }
            if (!n.getFluidState().isEmpty()
                    || n.hasBlockEntity()
                    || !n.isFaceSturdy(a.mc.level, at, side.getOpposite())) return false;
        }
        return water;
    }

    private boolean canPlace(BlockPos p) {
        var level = a.mc.level;
        if (!a.permitted(p)
                || p.equals(a.home)
                || p.equals(a.home.below())
                || !(level.getBlockState(p).isAir()
                        || powder
                                && level.getBlockState(p).is(Blocks.WATER)
                                && !level.getBlockState(p).getFluidState().isSource())
                || !level.getBlockState(p.above()).isAir()
                || !level.getEntitiesOfClass(
                                net.minecraft.world.entity.LivingEntity.class, new AABB(p))
                        .isEmpty()) return false;
        var below = level.getBlockState(p.below());
        if (below.hasBlockEntity()
                || below.is(Blocks.CRAFTING_TABLE)
                || !below.isFaceSturdy(level, p.below(), Direction.UP)
                || !below.getFluidState().isEmpty()) return false;
        if (raw == Blocks.PUMPKIN && (below.is(Blocks.SNOW_BLOCK) || below.is(Blocks.IRON_BLOCK)))
            return false;
        if (powder ? !curingCell(a, p) : !a.safeBreak(p)) return false;
        if (powder && p.atY(a.mc.player.getBlockY()).distSqr(a.mc.player.blockPosition()) > 1)
            return false;
        return Hands.hit(a.mc.player, p.below(), true) != null;
    }

    void tick() {
        if (a.travel.clock < wait) return;
        var p = a.mc.player;
        if (order.conversion == null) {
            var feet = p.blockPosition();
            var cell =
                    StreamSupport.stream(
                                    BlockPos.betweenClosed(
                                                    feet.offset(-3, -1, -3), feet.offset(3, 0, 3))
                                            .spliterator(),
                                    false)
                            .filter(this::canPlace)
                            .map(BlockPos::immutable)
                            .min(Comparator.comparingDouble(feet::distSqr))
                            .orElse(null);
            if (cell == null && powder) {
                for (BlockPos candidate :
                        BlockPos.betweenClosed(feet.offset(-4, -1, -4), feet.offset(4, 0, 4))) {
                    var n = a.mc.level.getBlockState(candidate);
                    if (!curingCell(a, candidate)
                            || !(n.isAir() || n.is(Blocks.WATER) && !n.getFluidState().isSource()))
                        continue;
                    BlockPos near = null;
                    for (Direction side : Direction.Plane.HORIZONTAL) {
                        var next = candidate.relative(side).above();
                        if (a.walkable(next)
                                && !feet.equals(next)
                                && (near == null || feet.distSqr(next) < feet.distSqr(near)))
                            near = next;
                    }
                    if (near != null && !a.travel.walk(p, near, 0)) return;
                }
            }
            if (cell == null) throw TaskFailure.pause(powder ? "curing" : "workspace");
            com.example.orepilot.OrePilot.LOGGER.debug(
                    "Processing {} at {} from {}", input, cell, p.blockPosition());
            order.conversion = new Step(cell, InventoryManager.countItem(p, input));
            since = a.travel.clock;
            actions = 0;
        }
        Step step = order.conversion;
        if (since == 0) since = a.travel.clock;
        BlockPos cell = step.cell;
        if (!a.available(cell) || a.travel.clock - since > 460 || actions > 4)
            throw TaskFailure.pause("field_stuck", cell.toShortString());
        var state = a.mc.level.getBlockState(cell);
        if (state.isAir() || powder && state.is(Blocks.WATER)) {
            if (step.cut) {
                a.done();
                a.collect(cell);
                order.conversion = null;
                wait = a.travel.clock + 19;
                return;
            }
            if (step.confirmed || step.before != InventoryManager.countItem(p, input)) {
                com.example.orepilot.OrePilot.LOGGER.debug(
                        "Interrupted conversion at {} state={} before={} after={}",
                        cell,
                        state,
                        step.before,
                        InventoryManager.countItem(p, input));
                throw TaskFailure.pause("field_unsafe", cell.toShortString());
            }
            if (!canPlace(cell)) {
                order.conversion = null;
                a.reset();
                wait = a.travel.clock + 8;
                return;
            }
            a.plant(cell, input);
            wait = a.travel.clock + 4;
            return;
        }
        if (state.hasBlockEntity() || !a.permitted(cell) || !state.is(raw) && !state.is(output))
            throw TaskFailure.pause("field_unsafe", cell.toShortString());
        if (!step.confirmed) {
            if (step.before - InventoryManager.countItem(p, input) != 1) return;
            step.confirmed = true;
            a.reset();
        }
        if (state.is(output)) {
            step.cut = true;
            a.breakBlock(cell, HarvestMode.AUTO, powder);
        } else if (!powder) {
            var hit = a.aim(cell, false);
            if (hit == null
                    || !InventoryManager.select(
                            a.mc,
                            s ->
                                    (raw == Blocks.PUMPKIN
                                                    ? s.is(Items.SHEARS)
                                                    : s.canPerformAction(ToolActions.AXE_STRIP))
                                            && (!s.isDamageableItem()
                                                    || s.getMaxDamage() - s.getDamageValue() > 1)))
                return;
            if (!(a.mc.hitResult instanceof BlockHitResult real)
                    || real.getType() != HitResult.Type.BLOCK
                    || !cell.equals(real.getBlockPos())) return;
            Hands.interact(a.mc, hit);
            actions++;
            wait = a.travel.clock + 12;
        }
    }
}

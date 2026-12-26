package com.example.orepilot.client;

import static com.example.orepilot.client.FieldSpec.Kind.*;
import static com.example.orepilot.client.OreSurvey.pos;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.Tags;
import net.minecraftforge.registries.ForgeRegistries;

/** Straight 1x2 headings, raised walkways and bottom-up repairs of dry shallow holes. */
final class Construction {
    private final FieldActions a;
    private final FieldTask job;
    private final BlockItem material;
    private BlockPos changing;
    private BlockState before;

    Construction(FieldActions a, FieldTask job) {
        this.a = a;
        this.job = job;
        var spec = job.spec;
        if (spec.kind() == TUNNEL) material = null;
        else {
            var id =
                    Targets.id(spec.item())
                            .orElseThrow(() -> TaskFailure.pause("building_material"));
            var item = ForgeRegistries.ITEMS.getValue(id);
            if (!(item instanceof BlockItem bi) || !suitable(bi, a))
                throw TaskFailure.pause("building_material");
            material = bi;
        }
    }

    private static boolean suitable(BlockItem block, FieldActions a) {
        var state = block.getBlock().defaultBlockState();
        return !state.hasBlockEntity()
                && !(block.getBlock() instanceof FallingBlock)
                && state.isCollisionShapeFullBlock(a.mc.level, a.mc.player.blockPosition())
                && !state.is(Blocks.MAGMA_BLOCK)
                && !state.is(Blocks.TNT)
                && !state.is(Blocks.CRAFTING_TABLE)
                && !state.is(Blocks.REDSTONE_BLOCK)
                && !state.is(Blocks.ICE)
                && !state.is(Blocks.SLIME_BLOCK)
                && !state.is(Blocks.HONEY_BLOCK)
                && !state.is(BlockTags.LEAVES);
    }

    boolean tick() {
        var level = a.mc.level;
        var spec = job.spec;
        if (changing != null && level.getBlockState(changing) != before) {
            boolean ok =
                    material == null
                            ? level.getBlockState(changing).isAir()
                            : level.getBlockState(changing).is(material.getBlock());
            if (!ok) throw TaskFailure.pause("field_unsafe", changing.toShortString());
            a.done();
            job.changed++;
            changing = null;
        }
        if (job.cursor >= spec.cells()) return true;
        BlockPos at = pos(spec.cell(job.cursor));
        if (!a.available(at)) {
            if (level.isOutsideBuildHeight(at) || !level.getWorldBorder().isWithinBounds(at))
                throw TaskFailure.pause("field_unsafe", at.toShortString());
            a.travel.walk(a.mc.player, at, 3);
            return false;
        }
        if (spec.kind() == TUNNEL) return tunnel(at);
        if (spec.kind() == FILL) return fill(at);
        if (level.getBlockState(at).is(material.getBlock())) return advance();
        if (!safeBase(at.below())
                || !level.getBlockState(at).isAir()
                || !level.getBlockState(at.above()).isAir()
                || !level.getBlockState(at.above(2)).isAir())
            throw TaskFailure.pause("field_unsafe", at.toShortString());
        place(at);
        return false;
    }

    private boolean tunnel(BlockPos at) {
        var level = a.mc.level;
        if (!safeBase(at.below()) || !a.available(at.above(2)))
            throw TaskFailure.pause("field_unsafe", at.toShortString());
        // Check both cuts before removing either. Never take the support from under the player.
        for (BlockPos p : new BlockPos[] {at.above(), at}) {
            var state = level.getBlockState(p);
            if (state.isAir()) continue;
            if (p.distSqr(a.home) <= 25 || !a.safeBreak(p) || !natural(state))
                throw TaskFailure.pause("field_unsafe", p.toShortString());
        }
        for (BlockPos p : new BlockPos[] {at.above(), at}) {
            var state = level.getBlockState(p);
            if (state.isAir()) continue;
            changing = p;
            before = state;
            a.breakBlock(
                    p, state.is(Tags.Blocks.ORES) ? HarvestRules.choose(state) : HarvestMode.AUTO);
            return false;
        }
        if (a.travel.walk(a.mc.player, at, 0)) return advance();
        return false;
    }

    private static boolean natural(BlockState state) {
        return Terrain.tunnel(state) || state.is(Tags.Blocks.ORES);
    }

    private boolean safeBase(BlockPos p) {
        var state = a.mc.level.getBlockState(p);
        return a.available(p)
                && state.getFluidState().isEmpty()
                && !state.hasBlockEntity()
                && !state.is(Blocks.MAGMA_BLOCK)
                && !state.is(Blocks.CAMPFIRE)
                && state.isFaceSturdy(a.mc.level, p, Direction.UP);
    }

    private boolean fill(BlockPos top) {
        if (!a.mc.level.getBlockState(top).isAir()) return advance();
        BlockPos floor = top.below();
        int depth = 1;
        while (depth <= 4 && a.mc.level.getBlockState(floor).isAir()) {
            depth++;
            floor = floor.below();
        }
        if (depth > 4 || !safeBase(floor) || !a.mc.level.getBlockState(top.above()).isAir()) {
            job.skipped.add(OreSurvey.point(top));
            return advance();
        }
        place(floor.above());
        return false;
    }

    private void place(BlockPos p) {
        if (p.equals(a.home)
                || !a.mc.level
                        .getEntities(
                                a.mc.player,
                                new net.minecraft.world.phys.AABB(p),
                                e -> e instanceof net.minecraft.world.entity.LivingEntity)
                        .isEmpty()) throw TaskFailure.pause("field_unsafe", p.toShortString());
        if (InventoryManager.countItem(a.mc.player, material) == 0)
            throw TaskFailure.pause("missing_item", material.getDescription());
        changing = p;
        before = a.mc.level.getBlockState(p);
        a.plant(p, material);
    }

    private boolean advance() {
        job.progress = ++job.cursor;
        a.reset();
        return job.cursor >= job.spec.cells();
    }
}

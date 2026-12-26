package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.point;

import com.example.orepilot.client.TunnelPlanner.Point;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;

import java.util.*;

/** Explicitly marked plot only. Never spread moss in the general mine or near the base. */
final class MossPlot {
    private final BlockPos seed;
    private final Set<BlockPos> substrate = new LinkedHashSet<>();
    private int next, attempts;
    private boolean aimed, waiting, planted;
    private int rounds;

    MossPlot(Point p) {
        seed = OreSurvey.pos(p);
    }

    static Point mark(Minecraft mc, BlockPos home) {
        if (!(mc.hitResult instanceof BlockHitResult hit)
                || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK)
            throw TaskFailure.pause("moss_aim");
        var at = hit.getBlockPos();
        if (home == null || home.distSqr(at) < 121 || DepotBook.protectedBlock(at))
            throw TaskFailure.pause("moss_home");
        if (mc.level.getBlockState(at).is(Blocks.MOSS_BLOCK)) return point(at);
        if (hit.getDirection() != Direction.UP
                || !mc.level.getBlockState(at.above()).isAir()
                || !mc.level.getBlockState(at).isFaceSturdy(mc.level, at, Direction.UP)
                || InventoryManager.countItem(mc.player, Items.MOSS_BLOCK) < 1)
            throw TaskFailure.pause("moss_aim");
        return point(at.above());
    }

    boolean tick(Minecraft mc, Travel travel, List<Point> harvest) {
        if (travel.clock < next) return false;
        if (!travel.walk(mc.player, seed, 2)) return false;
        var level = mc.level;
        if (waiting) {
            waiting = false;
            for (BlockPos p : substrate) {
                if (!p.equals(seed) && level.getBlockState(p).is(Blocks.MOSS_BLOCK))
                    harvest.add(point(p));
            }
            if (harvest.isEmpty()) throw TaskFailure.pause("moss_no_growth");
            return true;
        }
        if (++attempts > 64 || rounds >= 12) throw TaskFailure.pause("moss_no_growth");
        boolean plant = !level.getBlockState(seed).is(Blocks.MOSS_BLOCK);
        if (plant
                && (planted
                        || !level.getBlockState(seed).isAir()
                        || mc.player.blockPosition().equals(seed)))
            throw TaskFailure.pause("moss_aim");
        if (!plant && !level.getBlockState(seed.above()).isAir())
            throw TaskFailure.pause("moss_clear");
        substrate.clear();
        for (var pos : BlockPos.betweenClosed(seed.offset(-3, -5, -3), seed.offset(3, 5, 3))) {
            if (!level.hasChunkAt(pos)
                    || !level.getWorldBorder().isWithinBounds(pos)
                    || DepotBook.protectedBlock(pos)
                    || level.getBlockState(pos).hasBlockEntity())
                throw TaskFailure.pause("moss_home");
            if (!pos.equals(seed)
                    && level.getBlockState(pos).is(BlockTags.MOSS_REPLACEABLE)
                    && level.getBlockState(pos.above()).isAir()) substrate.add(pos.immutable());
        }
        if (substrate.isEmpty()) throw TaskFailure.pause("moss_clear");
        var wanted = plant ? Items.MOSS_BLOCK : Items.BONE_MEAL;
        if (InventoryManager.countItem(mc.player, wanted) == 0)
            throw TaskFailure.pause("moss_items", wanted.getDescription());
        if (!InventoryManager.select(mc, s -> s.is(wanted))) return false;
        var hit = Hands.hit(mc.player, plant ? seed.below() : seed, plant);
        if (hit == null) throw TaskFailure.pause("moss_aim");
        if (!aimed) {
            Hands.aim(mc.player, hit.getLocation());
            aimed = true;
            return false;
        }
        aimed = false;
        Hands.interact(mc, hit);
        next = travel.clock + 16;
        if (plant) planted = true;
        else {
            waiting = true;
            rounds++;
        }
        return false;
    }
}

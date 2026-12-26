package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.*;

import com.example.orepilot.client.DepotLayout.*;
import com.example.orepilot.client.DepotState.Build;
import com.example.orepilot.client.TunnelPlanner.Point;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.*;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

/** Conservative construction survey. Never excavate an obstruction to make the model fit. */
final class DepotSite {
    private static final Set<String> STONE =
            Set.of(
                    "stone",
                    "dirt",
                    "coarse_dirt",
                    "rooted_dirt",
                    "cobblestone",
                    "mossy_cobblestone",
                    "deepslate",
                    "cobbled_deepslate",
                    "polished_deepslate",
                    "deepslate_bricks",
                    "deepslate_tiles",
                    "stone_bricks",
                    "mossy_stone_bricks",
                    "cracked_stone_bricks",
                    "bricks",
                    "granite",
                    "polished_granite",
                    "diorite",
                    "polished_diorite",
                    "andesite",
                    "polished_andesite",
                    "smooth_stone",
                    "tuff",
                    "calcite",
                    "sandstone",
                    "smooth_sandstone",
                    "red_sandstone",
                    "smooth_red_sandstone",
                    "end_stone",
                    "end_stone_bricks",
                    "blackstone",
                    "polished_blackstone",
                    "polished_blackstone_bricks",
                    "basalt",
                    "smooth_basalt",
                    "mud_bricks",
                    "packed_mud",
                    "terracotta",
                    "nether_bricks",
                    "netherrack");
    private final Minecraft mc;
    private final DepotBook book;
    private final DepotState own;
    final DepotLayout layout;

    DepotSite(Minecraft mc, DepotBook book, DepotLayout layout) {
        this.mc = mc;
        this.book = book;
        this.own = book.depot();
        this.layout = layout;
    }

    static Item item(String id) {
        var key = Targets.id(id).orElseThrow(() -> TaskFailure.pause("missing_item", id));
        if (!ForgeRegistries.ITEMS.containsKey(key)) throw TaskFailure.pause("missing_item", id);
        return ForgeRegistries.ITEMS.getValue(key);
    }

    static Block block(String id) {
        if (item(id) instanceof BlockItem b) return b.getBlock();
        throw TaskFailure.pause("missing_item", id);
    }

    boolean material(String id) {
        var key = Targets.id(id).orElse(null);
        if (key == null || !(ForgeRegistries.ITEMS.getValue(key) instanceof BlockItem item))
            return false;
        var block = item.getBlock();
        var state = block.defaultBlockState();
        if (block instanceof FallingBlock
                || state.is(BlockTags.LOGS)
                || block instanceof InfestedBlock
                || block instanceof SlimeBlock
                || state.hasBlockEntity()
                || Terrain.dangerous(state)
                || state.getDestroySpeed(mc.level, pos(layout.entrance())) < 0
                || state.isSignalSource()
                || !state.isCollisionShapeFullBlock(mc.level, pos(layout.entrance()))
                || !state.canOcclude()
                || state.is(net.minecraftforge.common.Tags.Blocks.ORES)
                || state.is(net.minecraftforge.common.Tags.Blocks.STORAGE_BLOCKS)) return false;
        if (state.getTags().anyMatch(t -> t.location().toString().equals("orepilot:no_build")))
            return false;
        if (key.getNamespace().equals("minecraft"))
            return STONE.contains(key.getPath())
                    || state.is(BlockTags.PLANKS)
                    || key.getPath().endsWith("_concrete")
                    || key.getPath().endsWith("_terracotta") && !key.getPath().contains("glazed");
        String name = key.getPath();
        if (name.matches(
                ".*(ore_|crystal|diamond|emerald|gold|silver|uranium|netherite|radioactive|toxic|charged|explosive|machine|chest|barrel|energy|storage|magma|bomb|tnt).*"))
            return false;
        if (state.getDestroySpeed(mc.level, pos(layout.entrance())) > 12
                || state.getLightEmission() > 0) return false;
        if (name.matches(
                        "(polished_|cobbled_|smooth_)?(basalt|stone|cobblestone|sandstone|blackstone|soapstone|mudstone|slate|shale|gabbro|tuff|limestone|diorite|andesite|granite|marble|scoria|calcite|gravelstone|deepslate)(_bricks|_tiles|_cobblestone)?")
                && !name.contains("redstone")
                && !name.contains("gemstone")
                && !name.contains("lodestone")
                && !name.contains("glowstone")
                && !name.contains("bloodstone")
                && block.getClass() == Block.class) return true;
        return state.is(BlockTags.PLANKS)
                || state.getTags()
                        .map(t -> t.location().toString())
                        .anyMatch(
                                t ->
                                        t.equals("orepilot:building_blocks")
                                                || t.matches(
                                                        "forge:(cobblestone|stone|sandstone)(/.*)?"));
    }

    private boolean unsafeBase(BlockPos at) {
        var b = mc.level.getBlockState(at);
        return !b.isFaceSturdy(mc.level, at, Direction.UP)
                || Terrain.dangerous(b)
                || b.hasBlockEntity()
                || b.getBlock() instanceof FallingBlock
                || b.isSignalSource();
    }

    boolean matches(Part part, Build build) {
        var at = pos(part.at());
        var state = mc.level.getBlockState(at);
        if (!state.is(block(part.material(build.palette)))) return false;
        return part.facing() == 0 || state.getValue(ChestBlock.FACING) == facing(part);
    }

    Direction facing(Part part) {
        return Direction.fromDelta(layout.dz() * part.facing(), 0, -layout.dx() * part.facing());
    }

    Optional<Point> conflict(Phase phase, Build build) {
        var occupied = new HashMap<Point, Part>();
        if (build != null)
            for (int i = 0;
                    i < Math.min(phase.parts().size(), build.cursor + (build.placing ? 1 : 0));
                    i++) {
                var part = phase.parts().get(i);
                occupied.put(part.at(), part);
            }
        int middle = phase.lane() * DepotLayout.STRIDE;
        for (int v = 0; v <= phase.end(); v++)
            for (int u = middle - 1; u <= middle + 2; u++) {
                if (v > 0 && v < phase.start() && u != middle && u != middle + 1) continue;
                var base = pos(layout.at(u, -1, v));
                if (!mc.level.hasChunkAt(base)
                        || mc.level.isOutsideBuildHeight(base)
                        || !mc.level.getWorldBorder().isWithinBounds(base)
                        || unsafeBase(base)
                        || book.forbidden(point(base), own)) return Optional.of(point(base));
                for (int y = 0; y <= (v == 0 ? 2 : 5); y++) {
                    var p = layout.at(u, y, v);
                    var at = pos(p);
                    if (mc.level.isOutsideBuildHeight(at) || book.forbidden(p, own))
                        return Optional.of(p);
                    var state = mc.level.getBlockState(at);
                    if (v > 0 && v < phase.start()) {
                        if (y == 0 && unsafeBase(at)
                                || y >= 1 && y <= 3 && !state.isAir() && !state.is(Blocks.TORCH))
                            return Optional.of(p);
                        continue;
                    }
                    var expected = occupied.get(p);
                    if (expected != null && matches(expected, build)) continue;
                    if (!state.isAir()
                            || expected != null
                                    && !(build.placing
                                            && expected == phase.parts().get(build.cursor)))
                        return Optional.of(p);
                }
                for (var side : Direction.Plane.HORIZONTAL) {
                    var margin = base.relative(side);
                    if (!mc.level.hasChunkAt(margin)) return Optional.of(point(margin));
                    for (int h = 0; h <= 4; h++)
                        if (Terrain.dangerous(mc.level.getBlockState(margin.above(h))))
                            return Optional.of(point(margin.above(h)));
                }
            }
        return Optional.empty();
    }

    Phase next(Expansion direction) {
        Point obstruction = null;
        for (var index : own.availablePhases(direction)) {
            var phase = layout.phase(index);
            var hit = conflict(phase, own.pending);
            if (hit.isEmpty()) return phase;
            if (obstruction == null) obstruction = hit.get();
        }
        if (obstruction != null)
            throw TaskFailure.pause("depot_obstacle", pos(obstruction).toShortString());
        throw TaskFailure.pause("depot_limit");
    }
}

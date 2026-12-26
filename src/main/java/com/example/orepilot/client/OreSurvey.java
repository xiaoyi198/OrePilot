package com.example.orepilot.client;

import com.example.orepilot.client.TunnelPlanner.Point;
import com.example.orepilot.config.MiningProfile;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.*;

/** Read already loaded sections on the client thread, skipping empty or irrelevant palettes. */
final class OreSurvey {
    private static final int RADIUS = 40;
    private static final int LIMIT = 2048;
    private final Set<Block> targets;
    private final Point origin;
    private final int low, high;
    private final ArrayDeque<Point> sections = new ArrayDeque<>();
    private final Set<Point> ignored;
    private final List<Point> found = new ArrayList<>();
    private final BlockPos home;
    private final boolean surface;
    private final MineMemory memory;

    OreSurvey(
            ClientLevel level,
            BlockPos feet,
            BlockPos home,
            Set<Block> targets,
            MiningProfile profile,
            Set<Point> ignored,
            MineMemory memory) {
        this.memory = memory;
        this.targets = targets;
        this.home = home;
        surface =
                !targets.isEmpty()
                        && targets.stream()
                                .allMatch(
                                        b ->
                                                b.defaultBlockState()
                                                        .is(net.minecraft.tags.BlockTags.LOGS));
        this.ignored = ignored;
        origin = point(feet);
        low = Math.max(level.getMinBuildHeight() + 1, profile.minY);
        high = Math.min(level.getMaxBuildHeight() - 1, profile.maxY);
        if (low > high) throw TaskFailure.pause("height");
        List<Point> work = new ArrayList<>();
        for (int x = (origin.x() - RADIUS) >> 4; x <= (origin.x() + RADIUS) >> 4; x++)
            for (int z = (origin.z() - RADIUS) >> 4; z <= (origin.z() + RADIUS) >> 4; z++)
                for (int y = low >> 4; y <= high >> 4; y++)
                    work.add(new Point(x << 4, y << 4, z << 4));
        work.sort(Comparator.comparingInt(p -> VeinSelector.travelCost(origin, p.offset(8, 8, 8))));
        sections.addAll(work);
    }

    boolean advance(ClientLevel level) {
        int reads = 0;
        long deadline = System.nanoTime() + 1_500_000;
        for (int i = 0; i < 64 && !sections.isEmpty() && found.size() < LIMIT; i++) {
            if (i > 0 && (reads >= 8 || System.nanoTime() >= deadline)) break;
            Point base = sections.remove();
            // Terrain can change between jobs (retrogen, a regenerated chunk or a new vein).
            // Check the cheap palette even in known-empty sections. Never visit an
            // exhausted coordinate again simply because another block was added nearby.
            LevelChunk chunk = level.getChunkSource().getChunkNow(base.x() >> 4, base.z() >> 4);
            if (chunk == null) continue;
            var section = chunk.getSection(level.getSectionIndex(base.y()));
            if (section.hasOnlyAir()
                    || !section.maybeHas(state -> targets.contains(state.getBlock()))) {
                if (memory != null) memory.markEmpty(base);
                continue;
            }
            boolean contains = false;
            reads++;
            for (int y = Math.max(0, low - base.y()); y <= Math.min(15, high - base.y()); y++)
                for (int z = 0; z < 16; z++)
                    for (int x = 0; x < 16; x++) {
                        if (!targets.contains(section.getBlockState(x, y, z).getBlock())) continue;
                        Point p = base.offset(x, y, z);
                        if (memory != null && memory.mined(p)) continue;
                        // Edges outside this scan and temporarily rejected blocks keep the section
                        // live.
                        if (!contains && memory != null) memory.reopen(base);
                        contains = true;
                        if (Math.abs(p.x() - origin.x()) > RADIUS
                                || Math.abs(p.z() - origin.z()) > RADIUS
                                || ignored.contains(p)
                                || pos(p).distSqr(home) <= 25
                                || DepotBook.protectedBlock(pos(p))) continue;
                        if (surface && Math.abs(origin.y() - p.y()) > 12) continue;
                        found.add(p);
                        if (found.size() >= LIMIT) return true;
                    }
            if (!contains && memory != null) memory.markEmpty(base);
            if (found.size() >= 128) return true;
        }
        return sections.isEmpty() || found.size() >= LIMIT;
    }

    boolean hasMore() {
        return !sections.isEmpty();
    }

    List<Point> drain() {
        List<Point> batch = List.copyOf(found);
        found.clear();
        return batch;
    }

    static Point point(BlockPos p) {
        return new Point(p.getX(), p.getY(), p.getZ());
    }

    static BlockPos pos(Point p) {
        return new BlockPos(p.x(), p.y(), p.z());
    }
}

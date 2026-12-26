package com.example.orepilot.client;

import com.example.orepilot.config.MiningProfile;

import net.minecraft.world.level.block.Block;
import net.minecraftforge.registries.ForgeRegistries;

import java.nio.file.Path;
import java.util.Set;
import java.util.stream.Collectors;

/** Exhaustion is scoped to the precise set of blocks and Y range that was surveyed. */
final class MiningAtlas {
    final MineMemory memory;
    private final Path file;
    private int due;

    MiningAtlas(String world, MiningProfile profile, Set<Block> targets) {
        String ids =
                targets.stream()
                        .map(b -> String.valueOf(ForgeRegistries.BLOCKS.getKey(b)))
                        .sorted()
                        .collect(Collectors.joining(","));
        String filter = profile.minY + ".." + profile.maxY + " " + ids;
        file = WorldFiles.path("memory", world, profile.dimension, filter);
        memory = WorldFiles.read(file, MineMemory.class, MineMemory::new);
    }

    void flush(int now, boolean force) {
        if (!memory.dirty() || !force && now < due) return;
        due = now + 1200;
        if (!WorldFiles.write(file, memory))
            throw TaskFailure.pause("profile_io", file.getFileName().toString());
        memory.saved();
    }

    boolean clear() {
        return WorldFiles.write(file, new MineMemory());
    }
}

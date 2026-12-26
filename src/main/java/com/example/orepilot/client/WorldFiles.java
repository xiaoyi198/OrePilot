package com.example.orepilot.client;

import com.example.orepilot.OrePilot;
import com.google.gson.Gson;

import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.UUID;
import java.util.function.Supplier;

/** Store state locally. A server name, profile name or dimension is never used as a path. */
final class WorldFiles {
    private static final Gson JSON = new Gson();

    static String id(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)).toString();
    }

    static Path path(String kind, String world, String dimension, String scope) {
        return path(FMLPaths.CONFIGDIR.get(), kind, world, dimension, scope);
    }

    static Path path(Path root, String kind, String world, String dimension, String scope) {
        if (!kind.matches("[a-z]+")) throw new IllegalArgumentException("Invalid storage group");
        return root.resolve("orepilot")
                .resolve(kind)
                .resolve(id(world + "\n" + dimension + "\n" + scope) + ".json");
    }

    static <T> T read(Path path, Class<T> type, Supplier<T> empty) {
        if (!Files.exists(path)) return empty.get();
        try (var input = Files.newBufferedReader(path)) {
            T state = JSON.fromJson(input, type);
            if (state != null) return state;
        } catch (IOException | RuntimeException bad) {
            OrePilot.LOGGER.warn("Cannot load {}", path.getFileName(), bad);
        }
        throw TaskFailure.pause("profile_io", path.getFileName().toString());
    }

    static boolean write(Path path, Object value) {
        try {
            Files.createDirectories(path.getParent());
            Path tmp = Files.createTempFile(path.getParent(), "write-", ".tmp");
            try {
                try (var writer = Files.newBufferedWriter(tmp)) {
                    JSON.toJson(value, writer);
                }
                try {
                    Files.move(
                            tmp,
                            path,
                            StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
            return true;
        } catch (IOException | RuntimeException failure) {
            OrePilot.LOGGER.error("Cannot write {}", path.getFileName(), failure);
            return false;
        }
    }

    private WorldFiles() {}
}

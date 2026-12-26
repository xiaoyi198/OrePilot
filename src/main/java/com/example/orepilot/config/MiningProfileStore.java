package com.example.orepilot.config;

import com.example.orepilot.OrePilot;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.reflect.TypeToken;

import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class MiningProfileStore {
    public static final String FILE_NAME = "orepilot-profiles.json";

    private static final String PROFILES_FIELD = "profiles";
    private static final String ACTIVE_FIELD = "active";
    private static final String KEY_SEPARATOR = "\u0000";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, MiningProfile> PROFILES = new LinkedHashMap<>();
    private static final Map<String, String> ACTIVE_NAMES = new LinkedHashMap<>();
    private static boolean loaded;
    private static boolean unreadable;
    private static Path path;
    private static Path legacy;
    private static int revision;
    private static String failure = "";

    public static int revision() {
        return revision;
    }

    public static String failure() {
        return failure;
    }

    public static void bind(String worldId) {
        bind(FMLPaths.CONFIGDIR.get(), worldId);
    }

    static synchronized void bind(Path directory, String worldId) {
        UUID id = UUID.nameUUIDFromBytes(worldId.getBytes(StandardCharsets.UTF_8));
        Path next = directory.resolve("orepilot").resolve(id + ".json");
        if (next.equals(path)) return;
        clear();
        path = next;
        legacy = directory.resolve(FILE_NAME);
    }

    public static synchronized void clear() {
        PROFILES.clear();
        ACTIVE_NAMES.clear();
        loaded = unreadable = false;
        path = legacy = null;
        failure = "";
        revision++;
    }

    public static synchronized MiningProfile get(String dimension) {
        load();
        String activeName = ACTIVE_NAMES.get(dimension);
        if (activeName == null || activeName.isBlank()) activeName = "default";
        MiningProfile profile = PROFILES.get(key(dimension, activeName));
        if (profile == null) {
            profile = createDefault(dimension);
            profile.name = activeName;
            PROFILES.put(key(dimension, activeName), profile);
            ACTIVE_NAMES.put(dimension, activeName);
        }
        return profile;
    }

    public static synchronized List<MiningProfile> list(String dimension) {
        load();
        get(dimension);
        return PROFILES.values().stream()
                .filter(profile -> dimension.equals(profile.dimension))
                .sorted(
                        Comparator.comparing(
                                profile -> profile.name, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    public static synchronized String activeName(String dimension) {
        return get(dimension).name;
    }

    public static synchronized boolean activate(String dimension, String name) {
        load();
        if (!PROFILES.containsKey(key(dimension, name))) {
            return false;
        }
        ACTIVE_NAMES.put(dimension, name);
        save();
        return true;
    }

    public static synchronized boolean create(String dimension, String name) {
        load();
        String normalized = normalizeName(name);
        if (normalized.isEmpty() || PROFILES.containsKey(key(dimension, normalized))) {
            return false;
        }
        MiningProfile copy = get(dimension).copy(normalized);
        PROFILES.put(key(dimension, normalized), copy);
        ACTIVE_NAMES.put(dimension, normalized);
        save();
        return true;
    }

    public static synchronized boolean delete(String dimension, String name) {
        load();
        List<MiningProfile> profiles = list(dimension);
        if (profiles.size() <= 1 || !PROFILES.containsKey(key(dimension, name))) {
            return false;
        }
        PROFILES.remove(key(dimension, name));
        if (name.equals(ACTIVE_NAMES.get(dimension))) {
            String replacement =
                    profiles.stream()
                            .filter(profile -> !name.equals(profile.name))
                            .findFirst()
                            .map(profile -> profile.name)
                            .orElse("default");
            ACTIVE_NAMES.put(dimension, replacement);
        }
        save();
        return true;
    }

    public static synchronized void save() {
        load();
        revision++;
        if (unreadable || path == null) return;
        try {
            Files.createDirectories(path.getParent());
            JsonObject root = new JsonObject();
            root.add(PROFILES_FIELD, GSON.toJsonTree(PROFILES));
            root.add(ACTIVE_FIELD, GSON.toJsonTree(ACTIVE_NAMES));
            Path temp = Files.createTempFile(path.getParent(), "profiles-", ".tmp");
            try {
                Files.writeString(temp, GSON.toJson(root));
                try {
                    Files.move(
                            temp,
                            path,
                            StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temp);
            }
            failure = "";
        } catch (IOException problem) {
            failure = path.getFileName().toString();
            OrePilot.LOGGER.error("Could not save mining profiles to {}", path, problem);
        }
    }

    private static void load() {
        if (loaded || path == null) return;
        loaded = true;
        boolean migration = !Files.exists(path);
        Path source = migration ? legacy : path;
        if (!Files.exists(source)) return;
        try (Reader reader = Files.newBufferedReader(source)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonObject()) throw new JsonParseException("Expected a profile object");
            JsonObject object = root.getAsJsonObject();
            if (object.has(PROFILES_FIELD)) {
                if (!object.get(PROFILES_FIELD).isJsonObject())
                    throw new JsonParseException("Invalid profiles");
                Map<String, MiningProfile> parsed =
                        GSON.fromJson(
                                object.get(PROFILES_FIELD),
                                new TypeToken<Map<String, MiningProfile>>() {}.getType());
                if (parsed != null) {
                    parsed.values().forEach(MiningProfileStore::putLoaded);
                }
                Map<String, String> active =
                        GSON.fromJson(
                                object.get(ACTIVE_FIELD),
                                new TypeToken<Map<String, String>>() {}.getType());
                if (active != null) {
                    ACTIVE_NAMES.putAll(active);
                }
            } else {
                Map<String, MiningProfile> legacy =
                        GSON.fromJson(
                                object, new TypeToken<Map<String, MiningProfile>>() {}.getType());
                if (legacy != null) {
                    legacy.forEach(
                            (dimension, profile) -> {
                                if (profile != null) {
                                    profile.dimension = dimension;
                                    profile.name = "default";
                                    normalize(profile);
                                    PROFILES.put(key(dimension, "default"), profile);
                                    ACTIVE_NAMES.put(dimension, "default");
                                }
                            });
                }
            }
            // A legacy file identifies a dimension but cannot identify the world that owns its
            // stations.
            if (migration)
                PROFILES.values()
                        .forEach(
                                p -> {
                                    p.registeredChest = false;
                                    p.depotOrigin = "";
                                    p.homePosition =
                                            p.chestPosition =
                                                    p.craftingPosition =
                                                            p.supplyPosition =
                                                                    p.furnacePosition = "";
                                });
        } catch (IOException | JsonParseException | IllegalStateException problem) {
            PROFILES.clear();
            ACTIVE_NAMES.clear();
            unreadable = true;
            failure = source.getFileName().toString();
            OrePilot.LOGGER.error("Refusing to overwrite unreadable profiles {}", source, problem);
        }
    }

    private static void putLoaded(MiningProfile profile) {
        if (profile == null || profile.dimension == null || profile.dimension.isBlank()) {
            return;
        }
        normalize(profile);
        PROFILES.put(key(profile.dimension, profile.name), profile);
    }

    private static void normalize(MiningProfile profile) {
        if (profile.name == null || profile.name.isBlank()) {
            profile.name = "default";
        }
        if (profile.oreTargets == null) {
            profile.oreTargets = new ArrayList<>();
        }
        if (profile.oreBlacklist == null) {
            profile.oreBlacklist = new ArrayList<>();
        }
        if (profile.customSupplyItems == null) {
            profile.customSupplyItems = new ArrayList<>();
        }
        if (profile.homePosition == null) {
            profile.homePosition = "";
        }
        if (profile.depotOrigin == null) profile.depotOrigin = "";
        if (profile.chestPosition == null || !profile.registeredChest) {
            profile.chestPosition = "";
        }
        if (profile.craftingPosition == null) {
            profile.craftingPosition = "";
        }
        if (profile.harvestMode == null) profile.harvestMode = "AUTO";
        if (profile.furnacePosition == null) profile.furnacePosition = "";
        if (profile.supplyPosition == null) profile.supplyPosition = "";
        profile.oreTargets.removeIf(java.util.Objects::isNull);
        profile.oreBlacklist.removeIf(java.util.Objects::isNull);
        profile.customSupplyItems.removeIf(java.util.Objects::isNull);
        profile.durationMinutes = Math.max(0, Math.min(1440, profile.durationMinutes));
        profile.minimumFoodCount = Math.max(0, Math.min(256, profile.minimumFoodCount));
        profile.minimumCustomSupplyCount =
                Math.max(1, Math.min(256, profile.minimumCustomSupplyCount));
    }

    private static MiningProfile createDefault(String dimension) {
        MiningProfile profile = new MiningProfile(dimension);
        profile.name = "default";
        profile.oreTargets = new ArrayList<>(OrePilotConfig.ORE_BLOCKS.get());
        profile.oreBlacklist = new ArrayList<>(OrePilotConfig.ORE_BLACKLIST.get());
        profile.minY = OrePilotConfig.MINING_MIN_Y.get();
        profile.maxY = OrePilotConfig.MINING_MAX_Y.get();
        return profile;
    }

    private static String key(String dimension, String name) {
        return dimension + KEY_SEPARATOR + name;
    }

    private static String normalizeName(String value) {
        if (value == null) {
            return "";
        }
        return value.trim().replace(KEY_SEPARATOR, "").replaceAll("\\s+", "_");
    }

    private MiningProfileStore() {}
}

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
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MiningProfileStore {
    public static final String FILE_NAME = "orepilot-profiles.json";

    private static final String PROFILES_FIELD = "profiles";
    private static final String ACTIVE_FIELD = "active";
    private static final String KEY_SEPARATOR = "\u0000";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, MiningProfile> PROFILES = new LinkedHashMap<>();
    private static final Map<String, String> ACTIVE_NAMES = new LinkedHashMap<>();
    private static boolean loaded;

    public static synchronized MiningProfile get(String dimension) {
        load();
        String activeName = ACTIVE_NAMES.getOrDefault(dimension, "default");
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
                .sorted(Comparator.comparing(profile -> profile.name, String.CASE_INSENSITIVE_ORDER))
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
            String replacement = profiles.stream()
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
        Path path = FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
        try {
            Files.createDirectories(path.getParent());
            JsonObject root = new JsonObject();
            root.add(PROFILES_FIELD, GSON.toJsonTree(PROFILES));
            root.add(ACTIVE_FIELD, GSON.toJsonTree(ACTIVE_NAMES));
            try (Writer writer = Files.newBufferedWriter(path)) {
                GSON.toJson(root, writer);
            }
        } catch (IOException failure) {
            OrePilot.LOGGER.error("Could not save mining profiles to {}", path, failure);
        }
    }

    private static void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        Path path = FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
        if (!Files.exists(path)) {
            return;
        }
        try (Reader reader = Files.newBufferedReader(path)) {
            JsonElement root = JsonParser.parseReader(reader);
            if (!root.isJsonObject()) {
                return;
            }
            JsonObject object = root.getAsJsonObject();
            if (object.has(PROFILES_FIELD)) {
                Map<String, MiningProfile> parsed = GSON.fromJson(
                        object.get(PROFILES_FIELD),
                        new TypeToken<Map<String, MiningProfile>>() { }.getType()
                );
                if (parsed != null) {
                    parsed.values().forEach(MiningProfileStore::putLoaded);
                }
                Map<String, String> active = GSON.fromJson(
                        object.get(ACTIVE_FIELD),
                        new TypeToken<Map<String, String>>() { }.getType()
                );
                if (active != null) {
                    ACTIVE_NAMES.putAll(active);
                }
            } else {
                Map<String, MiningProfile> legacy = GSON.fromJson(
                        object, new TypeToken<Map<String, MiningProfile>>() { }.getType()
                );
                if (legacy != null) {
                    legacy.forEach((dimension, profile) -> {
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
        } catch (IOException | JsonParseException | IllegalStateException failure) {
            OrePilot.LOGGER.warn("Could not load mining profiles from {}; using defaults", path, failure);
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
        if (profile.chestPosition == null) {
            profile.chestPosition = "";
        }
        if (profile.craftingPosition == null) {
            profile.craftingPosition = "";
        }
        profile.minimumTorchCount = Math.max(0, Math.min(256, profile.minimumTorchCount));
        profile.minimumFoodCount = Math.max(0, Math.min(256, profile.minimumFoodCount));
        profile.minimumCustomSupplyCount = Math.max(1, Math.min(256, profile.minimumCustomSupplyCount));
    }

    private static MiningProfile createDefault(String dimension) {
        MiningProfile profile = new MiningProfile(dimension);
        profile.name = "default";
        profile.oreTargets = new ArrayList<>(OrePilotConfig.ORE_BLOCKS.get());
        profile.oreBlacklist = new ArrayList<>(OrePilotConfig.ORE_BLACKLIST.get());
        profile.minY = OrePilotConfig.MINING_MIN_Y.get();
        profile.maxY = OrePilotConfig.MINING_MAX_Y.get();
        profile.homePosition = legacyPositionForDimension(OrePilotConfig.HOME_POSITION.get(), dimension);
        profile.chestPosition = legacyPositionForDimension(OrePilotConfig.CHEST_POSITION.get(), dimension);
        profile.craftingPosition = legacyPositionForDimension(OrePilotConfig.CRAFTING_POSITION.get(), dimension);
        return profile;
    }

    private static String legacyPositionForDimension(String value, String dimension) {
        if (value == null || value.isBlank()) {
            return "";
        }
        int separator = value.indexOf('@');
        return separator > 0 && value.substring(0, separator).equals(dimension) ? value : "";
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

    private MiningProfileStore() {
    }
}

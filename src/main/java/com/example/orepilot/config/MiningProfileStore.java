package com.example.orepilot.config;

import com.example.orepilot.OrePilot;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public final class MiningProfileStore {
    public static final String FILE_NAME = "orepilot-profiles.json";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, MiningProfile> PROFILES = new LinkedHashMap<>();
    private static boolean loaded;

    public static synchronized MiningProfile get(String dimension) {
        load();
        return PROFILES.computeIfAbsent(dimension, MiningProfileStore::createDefault);
    }

    public static synchronized void save() {
        load();
        Path path = FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
        try {
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path)) {
                GSON.toJson(PROFILES, writer);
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
            Map<String, MiningProfile> parsed = GSON.fromJson(reader,
                    new com.google.gson.reflect.TypeToken<Map<String, MiningProfile>>() { }.getType());
            if (parsed != null) {
                parsed.forEach((dimension, profile) -> {
                    if (profile != null) {
                        if (profile.dimension == null || profile.dimension.isBlank()) {
                            profile.dimension = dimension;
                        }
                        if (profile.oreTargets == null) {
                            profile.oreTargets = new java.util.ArrayList<>();
                        }
                        if (profile.oreBlacklist == null) {
                            profile.oreBlacklist = new java.util.ArrayList<>();
                        }
                        PROFILES.put(dimension, profile);
                    }
                });
            }
        } catch (IOException | JsonParseException failure) {
            OrePilot.LOGGER.warn("Could not load mining profiles from {}; using defaults", path, failure);
        }
    }

    private static MiningProfile createDefault(String dimension) {
        MiningProfile profile = new MiningProfile(dimension);
        profile.oreTargets = new java.util.ArrayList<>(OrePilotConfig.ORE_BLOCKS.get());
        profile.oreBlacklist = new java.util.ArrayList<>(OrePilotConfig.ORE_BLACKLIST.get());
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

    private MiningProfileStore() {
    }
}

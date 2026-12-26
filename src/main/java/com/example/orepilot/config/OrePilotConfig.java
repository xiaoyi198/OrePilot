package com.example.orepilot.config;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.electronwill.nightconfig.core.io.ParsingException;
import com.electronwill.nightconfig.core.io.WritingException;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class OrePilotConfig {
    public static final String FILE_NAME = "orepilot-client.toml";
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> ORE_BLOCKS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> ORE_BLACKLIST;
    public static final ForgeConfigSpec.IntValue MINING_MIN_Y;
    public static final ForgeConfigSpec.IntValue MINING_MAX_Y;
    public static final ForgeConfigSpec.DoubleValue INVENTORY_FULL_THRESHOLD;
    public static final ForgeConfigSpec.DoubleValue MINIMUM_HEALTH;
    public static final ForgeConfigSpec.DoubleValue HOSTILE_RADIUS;
    public static final ForgeConfigSpec.EnumValue<CombatStrategy> COMBAT_STRATEGY;
    public static final ForgeConfigSpec.BooleanValue AUTO_EAT;
    public static final ForgeConfigSpec.BooleanValue AUTO_REVIVE;
    public static final ForgeConfigSpec.IntValue EAT_AT_HUNGER;
    public static final ForgeConfigSpec.BooleanValue AUTO_CRAFT_CHEST;
    public static final ForgeConfigSpec.EnumValue<ExecutionPolicy> EXECUTION_POLICY;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> ALLOWED_SERVERS;
    public static final ForgeConfigSpec.ConfigValue<List<? extends String>> PROTECTED_ITEMS;
    public static final ForgeConfigSpec.ConfigValue<String> HOME_POSITION;
    public static final ForgeConfigSpec.ConfigValue<String> CHEST_POSITION;
    public static final ForgeConfigSpec.ConfigValue<String> CRAFTING_POSITION;
    public static final ForgeConfigSpec.IntValue PATH_TIMEOUT_SECONDS;
    public static final ForgeConfigSpec.IntValue COMBAT_TIMEOUT_SECONDS;
    public static final ForgeConfigSpec.IntValue MAX_RETRIES;
    public static final ForgeConfigSpec.IntValue STORAGE_SCAN_RADIUS;
    public static final ForgeConfigSpec.BooleanValue AUTO_PLACE_CHEST;
    public static final ForgeConfigSpec.BooleanValue HUD_ENABLED;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("Mining targets. Protected entries take precedence over target tags.")
                .push("mining");
        ORE_BLOCKS =
                builder.defineList(
                        "oreBlocks",
                        List.of("#forge:ores/copper", "#forge:ores/iron", "#forge:ores/gold"),
                        OrePilotConfig::isTargetString);
        ORE_BLACKLIST =
                builder.defineList("oreBlacklist", List.of(), OrePilotConfig::isTargetString);
        MINING_MIN_Y = builder.defineInRange("minY", -64, -64, 320);
        MINING_MAX_Y = builder.defineInRange("maxY", 320, -64, 320);
        INVENTORY_FULL_THRESHOLD =
                builder.comment("Occupied inventory slot ratio that triggers depositing.")
                        .defineInRange("inventoryFullThreshold", 0.80D, 0.10D, 1.00D);
        MAX_RETRIES =
                builder.comment(
                                "Maximum retries before OrePilot enters ERROR instead of looping"
                                        + " forever.")
                        .defineInRange("maxRetries", 3, 1, 20);
        builder.pop();

        builder.comment("Threat detection and recovery behavior.").push("safety");
        MINIMUM_HEALTH =
                builder.comment(
                                "Retreat immediately at or below this many health points (20 = ten"
                                        + " hearts).")
                        .defineInRange("minimumHealth", 8.0D, 1.0D, 20.0D);
        HOSTILE_RADIUS = builder.defineInRange("hostileDetectionRadius", 12.0D, 1.0D, 32.0D);
        COMBAT_STRATEGY =
                builder.comment(
                                "COMBAT, RETREAT, or IGNORE. Low health always overrides this"
                                        + " setting.")
                        .defineEnum("combatStrategy", CombatStrategy.COMBAT);
        AUTO_EAT = builder.define("autoEat", true);
        AUTO_REVIVE =
                builder.comment(
                                "Automatically respawn after death and return home before"
                                        + " resuming.")
                        .define("autoRevive", true);
        EAT_AT_HUNGER = builder.defineInRange("eatAtHunger", 16, 1, 19);
        COMBAT_TIMEOUT_SECONDS = builder.defineInRange("combatTimeoutSeconds", 20, 5, 120);
        PATH_TIMEOUT_SECONDS = builder.defineInRange("pathTimeoutSeconds", 120, 15, 900);
        builder.pop();

        builder.comment("Warehouse and crafting behavior.").push("storage");
        HOME_POSITION =
                builder.comment("dimension@x,y,z; set with /orepilot sethome")
                        .define("homePosition", "", OrePilotConfig::isPositionString);
        CHEST_POSITION =
                builder.comment("dimension@x,y,z; set with /orepilot setchest")
                        .define("chestPosition", "", OrePilotConfig::isPositionString);
        CRAFTING_POSITION =
                builder.comment("dimension@x,y,z; set with /orepilot setcrafting")
                        .define("craftingPosition", "", OrePilotConfig::isPositionString);
        STORAGE_SCAN_RADIUS =
                builder.comment(
                                "Horizontal workbench search radius around home. Storage must be"
                                    + " registered.")
                        .defineInRange("storageScanRadius", 8, 2, 32);
        AUTO_CRAFT_CHEST =
                builder.comment(
                                "Craft needed chests using available materials and a real"
                                    + " workbench.")
                        .define("autoCraftChest", true);
        AUTO_PLACE_CHEST =
                builder.comment(
                                "Expand only inside the active warehouse plan when usable storage"
                                    + " runs out.")
                        .define("autoPlaceChest", true);
        HUD_ENABLED =
                builder.comment("Show the OrePilot status line above the hotbar.")
                        .define("hudEnabled", true);
        PROTECTED_ITEMS =
                builder.comment("Extra item ids that must never be deposited.")
                        .defineList(
                                "protectedItems",
                                List.of(),
                                OrePilotConfig::isResourceLocationString);
        builder.pop();

        builder.comment("Servers show a disclaimer. ALLOWLIST also limits accepted addresses.")
                .push("permissions");
        EXECUTION_POLICY = builder.defineEnum("executionPolicy", ExecutionPolicy.ASK_ON_JOIN);
        ALLOWED_SERVERS =
                builder.comment("Server addresses used when executionPolicy is ALLOWLIST.")
                        .defineList(
                                "allowedServers",
                                List.of("localhost"),
                                value -> value instanceof String s && !s.isBlank());
        builder.pop();

        SPEC = builder.build();
    }

    public static void save() {
        SPEC.save();
    }

    public static void setOreBlocks(List<String> ids) {
        ORE_BLOCKS.set(new ArrayList<>(ids));
        save();
    }

    public static void reloadFromDisk() throws ConfigReloadException {
        Path path = FMLPaths.CONFIGDIR.get().resolve(FILE_NAME);
        try (CommentedFileConfig file = CommentedFileConfig.builder(path).sync().build()) {
            file.load();
            SPEC.correct(file);

            ORE_BLOCKS.set(stringList(file, "mining.oreBlocks"));
            ORE_BLACKLIST.set(stringList(file, "mining.oreBlacklist"));
            MINING_MIN_Y.set(number(file, "mining.minY").intValue());
            MINING_MAX_Y.set(number(file, "mining.maxY").intValue());
            INVENTORY_FULL_THRESHOLD.set(
                    number(file, "mining.inventoryFullThreshold").doubleValue());
            MAX_RETRIES.set(number(file, "mining.maxRetries").intValue());

            MINIMUM_HEALTH.set(number(file, "safety.minimumHealth").doubleValue());
            HOSTILE_RADIUS.set(number(file, "safety.hostileDetectionRadius").doubleValue());
            COMBAT_STRATEGY.set(enumValue(file, "safety.combatStrategy", CombatStrategy.class));
            AUTO_EAT.set(file.get("safety.autoEat"));
            AUTO_REVIVE.set(file.get("safety.autoRevive"));
            EAT_AT_HUNGER.set(number(file, "safety.eatAtHunger").intValue());
            COMBAT_TIMEOUT_SECONDS.set(number(file, "safety.combatTimeoutSeconds").intValue());
            PATH_TIMEOUT_SECONDS.set(number(file, "safety.pathTimeoutSeconds").intValue());

            HOME_POSITION.set(file.get("storage.homePosition"));
            CHEST_POSITION.set(file.get("storage.chestPosition"));
            CRAFTING_POSITION.set(file.get("storage.craftingPosition"));
            STORAGE_SCAN_RADIUS.set(number(file, "storage.storageScanRadius").intValue());
            AUTO_CRAFT_CHEST.set(file.get("storage.autoCraftChest"));
            AUTO_PLACE_CHEST.set(file.get("storage.autoPlaceChest"));
            HUD_ENABLED.set(file.get("storage.hudEnabled"));
            PROTECTED_ITEMS.set(stringList(file, "storage.protectedItems"));

            EXECUTION_POLICY.set(
                    enumValue(file, "permissions.executionPolicy", ExecutionPolicy.class));
            ALLOWED_SERVERS.set(stringList(file, "permissions.allowedServers"));
            SPEC.save();
        } catch (ParsingException
                | WritingException
                | UncheckedIOException
                | ClassCastException
                | IllegalArgumentException failure) {
            throw new ConfigReloadException(
                    "Could not reload " + path + ": " + failure.getMessage(), failure);
        }
    }

    private static Number number(CommentedFileConfig file, String path) {
        Object value = file.get(path);
        if (value instanceof Number number) {
            return number;
        }
        throw new IllegalArgumentException(path + " must be numeric");
    }

    private static List<String> stringList(CommentedFileConfig file, String path) {
        Object value = file.get(path);
        if (!(value instanceof List<?> values)) {
            throw new IllegalArgumentException(path + " must be a list");
        }
        List<String> result = new ArrayList<>();
        for (Object entry : values) {
            if (!(entry instanceof String text)) {
                throw new IllegalArgumentException(path + " contains a non-string value");
            }
            result.add(text);
        }
        return result;
    }

    private static <T extends Enum<T>> T enumValue(
            CommentedFileConfig file, String path, Class<T> type) {
        Object value = file.get(path);
        if (type.isInstance(value)) {
            return type.cast(value);
        }
        if (value instanceof String text) {
            return Enum.valueOf(type, text.toUpperCase(java.util.Locale.ROOT));
        }
        throw new IllegalArgumentException(path + " is not a valid " + type.getSimpleName());
    }

    private static boolean isResourceLocationString(Object value) {
        if (!(value instanceof String text) || text.isBlank()) {
            return false;
        }
        String[] parts = text.split(":", -1);
        return parts.length == 2
                && !parts[0].isBlank()
                && !parts[1].isBlank()
                && text.equals(text.toLowerCase(java.util.Locale.ROOT));
    }

    private static boolean isTargetString(Object value) {
        if (!(value instanceof String text) || text.isBlank()) {
            return false;
        }
        if (text.startsWith("#")) {
            return isResourceLocationString(text.substring(1));
        }
        return isResourceLocationString(text);
    }

    private static boolean isPositionString(Object value) {
        if (!(value instanceof String text)) {
            return false;
        }
        if (text.isBlank()) {
            return true;
        }
        String[] dimensionAndPosition = text.split("@", -1);
        if (dimensionAndPosition.length != 2
                || !isResourceLocationString(dimensionAndPosition[0])) {
            return false;
        }
        String[] coordinates = dimensionAndPosition[1].split(",", -1);
        if (coordinates.length != 3) {
            return false;
        }
        try {
            Integer.parseInt(coordinates[0]);
            Integer.parseInt(coordinates[1]);
            Integer.parseInt(coordinates[2]);
            return true;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private OrePilotConfig() {}

    public static final class ConfigReloadException extends Exception {
        public ConfigReloadException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}

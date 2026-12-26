package com.example.orepilot.client;

import java.util.List;

/**
 * An explicitly supported survival operation. No target is guessed from an untrusted display name.
 */
enum Acquisition {
    MINE,
    TAGGED,
    FARM,
    SHEAR,
    MILK,
    STEW,
    HIVE,
    BERRY,
    PICKUP,
    WATER,
    CONVERT,
    TIMBER;

    boolean digging() {
        return this == MINE || this == TAGGED;
    }

    static Acquisition method(String id) {
        if (!id.startsWith("minecraft:")) return MINE;
        String path = id.substring(10);
        if (path.endsWith("_wool")) return SHEAR;
        if (path.endsWith("_concrete")
                || path.startsWith("stripped_")
                        && (path.endsWith("_log")
                                || path.endsWith("_stem")
                                || path.equals("stripped_bamboo_block"))) return CONVERT;
        return switch (path) {
            case "honeycomb", "honey_bottle" -> HIVE;
            case "milk_bucket" -> MILK;
            case "mushroom_stew" -> STEW;
            case "sweet_berries", "glow_berries" -> BERRY;
            case "egg" -> PICKUP;
            case "water_bucket" -> WATER;
            case "carved_pumpkin" -> CONVERT;
            case "wheat",
                            "wheat_seeds",
                            "carrot",
                            "potato",
                            "beetroot",
                            "beetroot_seeds",
                            "nether_wart",
                            "sugar_cane",
                            "bamboo",
                            "cocoa_beans",
                            "cactus" ->
                    FARM;
            case "oak_log", "birch_log", "spruce_log", "jungle_log", "acacia_log", "cherry_log" ->
                    TIMBER;
            default -> MINE;
        };
    }

    // This resource is consumed once per item. Durable tools are checked separately.
    String consumes(String id) {
        return switch (this) {
            case HIVE -> id.equals("minecraft:honey_bottle") ? "minecraft:glass_bottle" : null;
            case MILK, WATER -> "minecraft:bucket";
            case STEW -> "minecraft:bowl";
            case CONVERT ->
                    id.endsWith("_concrete")
                            ? id + "_powder"
                            : id.endsWith("carved_pumpkin")
                                    ? "minecraft:pumpkin"
                                    : id.replace("minecraft:stripped_", "minecraft:");
            default -> null;
        };
    }

    List<String> targets(String id) {
        return switch (this) {
            case FARM ->
                    List.of(
                            switch (id) {
                                case "minecraft:carrot" -> "minecraft:carrots";
                                case "minecraft:potato" -> "minecraft:potatoes";
                                case "minecraft:wheat_seeds" -> "minecraft:wheat";
                                case "minecraft:beetroot", "minecraft:beetroot_seeds" ->
                                        "minecraft:beetroots";
                                case "minecraft:cocoa_beans" -> "minecraft:cocoa";
                                default -> id;
                            });
            case TIMBER -> List.of(id);
            case HIVE -> List.of("minecraft:bee_nest", "minecraft:beehive");
            case BERRY ->
                    id.endsWith("sweet_berries")
                            ? List.of("minecraft:sweet_berry_bush")
                            : List.of("minecraft:cave_vines", "minecraft:cave_vines_plant");
            default -> List.of();
        };
    }
}

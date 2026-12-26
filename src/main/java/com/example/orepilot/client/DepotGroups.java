package com.example.orepilot.client;

/** Consolidate related low-volume classes. Exact tag, mod and item pins remain authoritative. */
final class DepotGroups {
    static String family(String id, String base) {
        if (id.startsWith("minecraft:")) {
            String path = id.substring(10);
            switch (path) {
                case "coal", "charcoal", "coal_block", "dried_kelp_block" -> {
                    return "fuel";
                }
                case "stick", "bamboo", "scaffolding" -> {
                    return "wood";
                }
                case "torch",
                        "soul_torch",
                        "lantern",
                        "soul_lantern",
                        "sea_lantern",
                        "glowstone",
                        "ochre_froglight",
                        "verdant_froglight",
                        "pearlescent_froglight",
                        "shroomlight",
                        "candle",
                        "end_rod" -> {
                    return "lighting";
                }
                case "bucket",
                        "compass",
                        "clock",
                        "recovery_compass",
                        "spyglass",
                        "saddle",
                        "lead",
                        "name_tag",
                        "arrow",
                        "spectral_arrow",
                        "tipped_arrow",
                        "shield",
                        "totem_of_undying",
                        "brush",
                        "shears",
                        "flint_and_steel",
                        "ender_eye",
                        "elytra",
                        "fishing_rod" -> {
                    return "equipment";
                }
                case "egg",
                        "bone_meal",
                        "sugar_cane",
                        "kelp",
                        "lily_pad",
                        "vine",
                        "moss_block",
                        "moss_carpet",
                        "fern",
                        "dandelion",
                        "poppy",
                        "wheat_seeds",
                        "cactus",
                        "azalea",
                        "flowering_azalea",
                        "cocoa_beans",
                        "nether_wart",
                        "pumpkin",
                        "melon",
                        "weeping_vines",
                        "twisting_vines" -> {
                    return "harvest";
                }
                case "flint",
                        "clay_ball",
                        "clay",
                        "dirt",
                        "mud",
                        "soul_sand",
                        "soul_soil",
                        "coarse_dirt",
                        "gravel",
                        "podzol",
                        "rooted_dirt",
                        "grass_block",
                        "snowball",
                        "snow_block" -> {
                    return "earth";
                }
                case "calcite",
                        "netherrack",
                        "blackstone",
                        "end_stone",
                        "tuff",
                        "deepslate",
                        "basalt",
                        "smooth_basalt",
                        "dripstone_block" -> {
                    return "stonework";
                }
            }
        }
        return switch (base) {
            case "#forge:tools", "#forge:armors" -> "equipment";
            case "#forge:crops", "#forge:seeds", "#forge:mushrooms" -> "harvest";
            case "#forge:sand", "#forge:gravel" -> "earth";
            case "#forge:sandstone", "#forge:stone" -> "stonework";
            default -> base;
        };
    }

    private DepotGroups() {}
}

package com.example.orepilot.client;

import com.example.orepilot.OrePilot;
import com.google.gson.Gson;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class SourceGuide {
    record Entry(List<String> items, String type, String zh, String en, String url) {}

    private static final Map<String, List<Entry>> hints = new HashMap<>();
    private static boolean loaded;
    private static final Map<String, Integer> difficulty = new HashMap<>();

    static String difficulty(String id) {
        hints(id);
        var value = difficulty.get(id);
        return value == null
                ? ""
                : Component.translatable("demand.orepilot.level_" + value).getString();
    }

    static boolean unavailable(String id) {
        return hints(id).stream().anyMatch(h -> h.type().equals("unavailable"));
    }

    static List<Entry> hints(String name) {
        if (!loaded) {
            loaded = true;
            try (var in =
                    SourceGuide.class.getResourceAsStream(
                            "/assets/orepilot/guides/difficulty_1_20_1.json")) {
                if (in != null) {
                    var entries =
                            com.google.gson.JsonParser.parseReader(
                                            new InputStreamReader(in, StandardCharsets.UTF_8))
                                    .getAsJsonObject();
                    for (var group : entries.entrySet())
                        for (var item : group.getValue().getAsJsonArray())
                            difficulty.put(
                                    "minecraft:" + item.getAsString(),
                                    Integer.parseInt(group.getKey()));
                }
            } catch (Exception invalid) {
                OrePilot.LOGGER.warn("Could not load difficulty estimates", invalid);
            }
            try (var in =
                    SourceGuide.class.getResourceAsStream(
                            "/assets/orepilot/guides/vanilla_1_20_1.json")) {
                if (in != null) {
                    var data =
                            new Gson()
                                    .fromJson(
                                            new InputStreamReader(in, StandardCharsets.UTF_8),
                                            Entry[].class);
                    for (var line : data)
                        for (String key : line.items)
                            hints.computeIfAbsent("minecraft:" + key, k -> new ArrayList<>())
                                    .add(line);
                    OrePilot.LOGGER.info("Loaded vanilla hints for {} items", hints.size());
                }
            } catch (Exception invalid) {
                OrePilot.LOGGER.warn("Could not load vanilla hints", invalid);
            }
        }
        return hints.getOrDefault(name, List.of());
    }

    static String label(String id) {
        var key = Targets.id(id).orElse(null);
        if (key == null || !ForgeRegistries.ITEMS.containsKey(key)) return id;
        String primary =
                new ItemStack(ForgeRegistries.ITEMS.getValue(key)).getHoverName().getString();
        if (key.getNamespace().equals("minecraft")) {
            String path = key.getPath();
            if (path.endsWith("_smithing_template")) {
                String name =
                        path.replace("_armor_trim_smithing_template", "")
                                .replace("_smithing_template", "");
                String loc =
                        path.startsWith("netherite_")
                                ? "upgrade.minecraft."
                                : "trim_pattern.minecraft.";
                return primary + " / " + Component.translatable(loc + name).getString();
            }
            if (path.endsWith("_banner_pattern"))
                return primary
                        + " / "
                        + Component.translatable("item.minecraft." + path + ".desc").getString();
            if (path.startsWith("music_disc_")) return primary + " / " + path.substring(11);
            if (path.endsWith("potion") || path.equals("tipped_arrow"))
                return Component.translatable("demand.orepilot." + path).getString();
        }
        return primary;
    }

    static List<String> lines(String item) {
        List<String> lines = new ArrayList<>();
        boolean chinese = Minecraft.getInstance().options.languageCode.startsWith("zh");
        for (var line : hints(item)) {
            lines.add(chinese ? line.zh : line.en);
            if (line.url != null && line.url.startsWith("https://minecraft.wiki/w/"))
                lines.add(
                        "Minecraft Wiki  ·  "
                                + java.net.URLDecoder.decode(
                                                line.url.substring(
                                                        "https://minecraft.wiki/w/".length()),
                                                StandardCharsets.UTF_8)
                                        .replace('_', ' '));
        }
        if (hints(item).stream().anyMatch(h -> h.type().equals("unavailable"))) return lines;
        Map<String, List<String>> byType = new TreeMap<>();
        for (var drop : LootIndex.get().sources(item)) {
            String key = drop.location();
            String name =
                    switch (drop.group()) {
                        case "blocks" ->
                                Component.translatable("block.minecraft." + key).getString();
                        case "entities" ->
                                Component.translatable(
                                                "entity.minecraft." + key.replaceAll("/.*", ""))
                                        .getString();
                        default -> key;
                    };
            if (drop.silk() || drop.shears())
                name +=
                        " ("
                                + MiningJob.label(
                                                drop.silk()
                                                        ? drop.shears()
                                                                ? HarvestMode.SILK_OR_SHEARS
                                                                : HarvestMode.SILK
                                                        : HarvestMode.SHEARS)
                                        .getString()
                                + ")";
            var options = byType.computeIfAbsent(drop.group(), k -> new ArrayList<>());
            if (!options.contains(name)) options.add(name);
        }
        byType.forEach(
                (group, options) ->
                        lines.add(
                                Component.translatable("demand.orepilot." + group).getString()
                                        + "  "
                                        + String.join(" / ", options)));
        return lines;
    }

    private SourceGuide() {}
}

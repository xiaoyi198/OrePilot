package com.example.orepilot.client;

import com.example.orepilot.OrePilot;
import com.google.gson.*;

import net.minecraft.Util;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.VanillaPackResourcesBuilder;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * Describes possible sources, not guaranteed drops. Reads only the vanilla data distributed with
 * this installation, never a remote world's private data pack.
 */
final class LootIndex {
    record Drop(
            String group,
            String location,
            boolean silk,
            boolean shears,
            boolean fortune,
            boolean conditional) {}

    private final Map<String, List<Drop>> drops = new HashMap<>();
    private final Set<String> fortuneBlocks = new HashSet<>();
    private int tables;
    private static CompletableFuture<LootIndex> future;

    static synchronized void prepare() {
        if (future == null)
            future = CompletableFuture.supplyAsync(LootIndex::load, Util.backgroundExecutor());
    }

    static LootIndex get() {
        prepare();
        return future.join();
    }

    List<Drop> sources(String id) {
        return drops.getOrDefault(id, List.of());
    }

    int items() {
        return drops.size();
    }

    int tables() {
        return tables;
    }

    boolean boosts(String blockId) {
        return fortuneBlocks.contains(blockId);
    }

    private static LootIndex load() {
        LootIndex index = new LootIndex();
        try (var resources =
                new VanillaPackResourcesBuilder()
                        .pushJarResources()
                        .exposeNamespace("minecraft")
                        .build()) {
            resources.listResources(
                    PackType.SERVER_DATA,
                    "minecraft",
                    "loot_tables",
                    (path, stream) -> {
                        String file = path.getPath();
                        if (!file.endsWith(".json") || !file.startsWith("loot_tables/")) return;
                        String name = file.substring("loot_tables/".length(), file.length() - 5);
                        try (var reader =
                                new InputStreamReader(stream.get(), StandardCharsets.UTF_8)) {
                            index.read(name, JsonParser.parseReader(reader).getAsJsonObject());
                        } catch (Exception bad) {
                            OrePilot.LOGGER.debug("Could not index {}", file, bad);
                        }
                    });
        } catch (RuntimeException problem) {
            OrePilot.LOGGER.warn("Vanilla acquisition hints unavailable", problem);
        }
        OrePilot.LOGGER.info(
                "Indexed {} vanilla loot tables, {} possible items",
                index.tables,
                index.drops.size());
        return index;
    }

    void read(String name, JsonObject root) {
        int separator = name.indexOf('/');
        if (separator < 0) return;
        String group = name.substring(0, separator);
        String location = name.substring(separator + 1);
        if (!root.has("pools")) return;
        tables++;
        for (var element : root.getAsJsonArray("pools")) {
            var pool = element.getAsJsonObject();
            if (!pool.has("entries")) continue;
            String conditions = flags(pool);
            for (var entry : pool.getAsJsonArray("entries"))
                visit(group, location, entry.getAsJsonObject(), conditions);
        }
    }

    private static String flags(JsonObject object) {
        return String.valueOf(object.get("conditions")) + object.get("functions");
    }

    private void visit(String group, String at, JsonObject entry, String context) {
        String flags = context + flags(entry);
        if (entry.has("children")) {
            for (var child : entry.getAsJsonArray("children"))
                visit(group, at, child.getAsJsonObject(), flags);
        }
        if (!entry.has("name")
                || !entry.has("type")
                || !"minecraft:item".equals(entry.get("type").getAsString())) return;
        String item = entry.get("name").getAsString();
        if (item.equals("minecraft:book") && flags.contains("minecraft:enchant"))
            item = "minecraft:enchanted_book";
        boolean silk =
                flags.contains("minecraft:silk_touch") && !flags.contains("minecraft:inverted");
        boolean shears =
                flags.contains("minecraft:shears") && !flags.contains("minecraft:inverted");
        boolean fortune = flags.contains("minecraft:fortune");
        boolean conditional =
                flags.contains("random_chance")
                        || flags.contains("block_state_property")
                        || flags.contains("table_bonus")
                        || !group.equals("blocks");
        Drop drop = new Drop(group, at, silk, shears, fortune, conditional);
        var results = drops.computeIfAbsent(item, ignored -> new ArrayList<>());
        if (!results.contains(drop)) results.add(drop);
        if (fortune && group.equals("blocks")) fortuneBlocks.add("minecraft:" + at);
    }
}

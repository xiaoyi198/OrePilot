package com.example.orepilot.client;

import com.example.orepilot.OrePilot;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.IOException;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/** User-invoked acquisition audit. Split over client ticks so large mod lists stay interactive. */
final class CatalogExporter {
    private static CatalogExporter active;
    private final RecipeCatalog catalog;
    private final StringBuilder csv = new StringBuilder("\uFEFF");
    private final List<String> items;
    private final boolean zh;
    private int cursor, limited, errors;
    private final Map<String, Integer> totals = new LinkedHashMap<>();

    private CatalogExporter(Minecraft mc) {
        zh = mc.options.languageCode.startsWith("zh");
        catalog = new RecipeCatalog(mc, Map.of());
        items =
                ForgeRegistries.ITEMS.getValues().stream()
                        .filter(i -> i != Items.AIR)
                        .map(i -> String.valueOf(ForgeRegistries.ITEMS.getKey(i)))
                        .sorted()
                        .toList();
        row(
                zh ? "物品 ID" : "Item ID",
                zh ? "物品名" : "Item",
                zh ? "获取方式" : "Route",
                zh ? "可采原料" : "Gather",
                zh ? "需手动" : "Other",
                zh ? "熔炼次数" : "Smelts",
                zh ? "工具及方块" : "Tools and blocks",
                zh ? "配方步骤" : "Recipes",
                zh ? "获取条件与其他途径" : "Conditions and alternatives",
                zh ? "资料来源" : "Sources",
                zh ? "作业自备耗材" : "Required consumables",
                zh ? "原版获取难度" : "Vanilla difficulty");
    }

    static void start() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        if (active == null) active = new CatalogExporter(mc);
        ProfileActions.notifyPlayer(
                Component.translatable(
                        "message.orepilot.exporting", active.cursor, active.items.size()));
    }

    static void cancel() {
        active = null;
    }

    static void tick(Minecraft mc) {
        if (active == null) return;
        if (mc.player == null || mc.level == null) {
            cancel();
            return;
        }
        if (AutomationController.INSTANCE.running()) return;
        long end = System.nanoTime() + 3_000_000;
        for (int i = 0; i < 32 && active.cursor < active.items.size(); i++) {
            String id = active.items.get(active.cursor++);
            active.add(id);
            if (System.nanoTime() > end) break;
        }
        if (active.cursor == active.items.size()) {
            var done = active;
            active = null;
            done.save();
        }
    }

    private void add(String id) {
        try {
            var hints = SourceGuide.hints(id);
            var result = new MaterialPlanner(catalog).plan(Map.of(id, 1), Map.of());
            String category;
            if (hints.stream().anyMatch(h -> "unavailable".equals(h.type())))
                category = zh ? "生存不可得" : "Unavailable";
            else if (result.gather().containsKey(id))
                category =
                        result.sources().get(id).method().digging()
                                ? zh ? "直接采集" : "Harvest"
                                : zh ? "条件采集" : "Local interaction";
            else if (!result.machines().isEmpty()) category = zh ? "机器用料估算" : "Machine estimate";
            else if (!result.crafts().isEmpty())
                category =
                        result.manual().isEmpty()
                                ? zh ? "配方可拆解" : "Recipe"
                                : zh ? "配方含手动步骤" : "Recipe + manual";
            else category = zh ? "特殊或手动" : "Special or manual";
            totals.merge(category, 1, Integer::sum);
            String targets =
                    result.sources().values().stream()
                            .map(
                                    s ->
                                            LocalHarvest.label(s).getString()
                                                    + " "
                                                    + String.join(" / ", s.blocks()))
                            .collect(Collectors.joining(" • "));
            String notes =
                    hints.stream()
                            .map(h -> zh ? h.zh() : h.en())
                            .distinct()
                            .collect(Collectors.joining("  "));
            if (!result.machines().isEmpty())
                notes =
                        Component.translatable("demand.orepilot.machine").getString()
                                + " "
                                + String.join(", ", result.machines().values())
                                + " "
                                + notes;
            String links =
                    hints.stream()
                            .map(SourceGuide.Entry::url)
                            .distinct()
                            .collect(Collectors.joining("  "));
            row(
                    id,
                    SourceGuide.label(id),
                    category,
                    summary(result.gather()),
                    summary(result.manual()),
                    Integer.toString(result.smelts()),
                    targets,
                    summary(result.crafts()),
                    notes,
                    links,
                    summary(result.supplies()),
                    SourceGuide.difficulty(id));
        } catch (MaterialPlanner.Limit bound) {
            limited++;
            row(
                    id,
                    SourceGuide.label(id),
                    zh ? "配方展开超限" : "Limit",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "");
            OrePilot.LOGGER.debug("Recipe bound reached for {}", id);
        } catch (RuntimeException failure) {
            errors++;
            row(id, id, zh ? "需检查配方" : "Review recipe", "", "", "", "", "", "", "", "", "");
            OrePilot.LOGGER.warn("Could not audit {}", id, failure);
        }
    }

    private static String summary(Map<String, Integer> values) {
        return values.entrySet().stream()
                .map(e -> e.getKey() + " × " + e.getValue())
                .collect(Collectors.joining(" / "));
    }

    private void row(String... cols) {
        for (int i = 0; i < cols.length; i++) {
            if (i != 0) csv.append(',');
            String value = cols[i].strip();
            if (!value.isEmpty() && "=+-@".indexOf(value.charAt(0)) >= 0) value = "'" + value;
            csv.append('"').append(value.replace("\"", "\"\"")).append('"');
        }
        csv.append("\r\n");
    }

    private void save() {
        try {
            Path folder = FMLPaths.CONFIGDIR.get().resolve("orepilot/reports");
            Files.createDirectories(folder);
            Path file =
                    folder.resolve(
                            "catalog-"
                                    + LocalDateTime.now()
                                            .format(
                                                    DateTimeFormatter.ofPattern(
                                                            "yyyyMMdd-HHmmss-SSS"))
                                    + ".csv");
            Files.writeString(file, csv, StandardOpenOption.CREATE_NEW);
            ProfileActions.notifyPlayer(
                    Component.translatable(
                            "message.orepilot.exported",
                            items.size(),
                            file.getFileName().toString(),
                            limited + errors));
            OrePilot.LOGGER.info(
                    "Catalog {}: {} items, {} limited, {} errors, {}",
                    file.getFileName(),
                    items.size(),
                    limited,
                    errors,
                    totals);
        } catch (IOException ex) {
            OrePilot.LOGGER.error("Could not save catalog", ex);
            ProfileActions.notifyPlayer(
                    Component.translatable("error.orepilot.profile_io", "catalog.csv"));
        }
    }
}

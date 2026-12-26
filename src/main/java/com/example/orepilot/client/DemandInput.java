package com.example.orepilot.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

final class DemandInput {
    static Map<String, Integer> parse(String text, Map<String, String> labels) {
        Map<String, String> names = new HashMap<>();
        for (var e : labels.entrySet())
            names.merge(e.getValue().toLowerCase(Locale.ROOT), e.getKey(), (a, b) -> "");
        return DemandText.parse(
                text,
                name -> {
                    String raw = name.toLowerCase(Locale.ROOT);
                    boolean tag = raw.startsWith("#");
                    var key = Targets.id(tag ? raw.substring(1) : raw).orElse(null);
                    if (key != null) {
                        if (tag) {
                            var values =
                                    ForgeRegistries.ITEMS
                                            .tags()
                                            .getTag(TagKey.create(Registries.ITEM, key));
                            if (!values.isEmpty()) return "#" + key;
                        } else if (ForgeRegistries.ITEMS.containsKey(key)) return key.toString();
                    }
                    return names.get(raw);
                });
    }

    static Map<String, String> names() {
        Map<String, String> result = new HashMap<>();
        for (var item : ForgeRegistries.ITEMS.getValues()) {
            if (item == Items.AIR) continue;
            String id = String.valueOf(ForgeRegistries.ITEMS.getKey(item));
            result.put(id, SourceGuide.label(id));
        }
        return result;
    }

    static MaterialPlanner.Result calculate(
            Minecraft mc, Map<String, Integer> request, Stocktake stock) {
        var inventory = RecipeCatalog.inventory(mc);
        if (stock != null) stock.items.forEach((key, n) -> inventory.merge(key, n, Integer::sum));
        return new MaterialPlanner(new RecipeCatalog(mc, inventory)).plan(request, inventory);
    }

    static void warnMachines(MaterialPlanner.Result result) {
        if (!result.machines().isEmpty())
            ProfileActions.notifyPlayer(
                    net.minecraft.network.chat.Component.translatable("demand.orepilot.machine"));
    }

    static MaterialOrder prepare(
            Minecraft mc, MaterialPlanner.Result plan, Stocktake stock, TunnelPlanner.Point plot) {
        var result = new MaterialOrder(plan);
        result.mossPlot = plot;
        if (stock != null) {
            var pack = RecipeCatalog.inventory(mc);
            plan.used()
                    .forEach(
                            (id, n) ->
                                    result.deposit(id, Math.max(0, n - pack.getOrDefault(id, 0))));
        }
        return result;
    }

    private DemandInput() {}
}

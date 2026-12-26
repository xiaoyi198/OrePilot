package com.example.orepilot.client;

import com.example.orepilot.config.MiningProfileStore;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import net.minecraft.client.Minecraft;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

/**
 * Completions keep the typed schedule and earlier list entries, replacing only the current token.
 */
enum CommandHints {
    DEPOT,
    JOB,
    WORK,
    ITEM,
    LIST,
    BLOCK,
    TARGET,
    PROFILE,
    NONE,
    ITEM_ID,
    MATERIAL,
    RULE,
    SHELF,
    EXTERNAL;

    record Part(int start, CommandHints kind, List<String> names) {}

    private static final String COUNTS = "1 8 16 32 64 128 256";
    private static final String WAREHOUSE =
            "plan build resize expand auto scan status sort register lock unlock protect unprotect"
                + " zone reserve search locate get put use recover unregister";

    private static Part options(int start, String values) {
        return new Part(start, NONE, values.isEmpty() ? List.of() : List.of(values.split(" ")));
    }

    private static Part dynamic(int start, CommandHints kind) {
        return new Part(start, kind, List.of());
    }

    Part parse(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        if (this == PROFILE || this == TARGET || this == BLOCK) return dynamic(0, this);
        if (this == LIST) {
            int i = 0;
            for (int j = 0; j < raw.length(); j++)
                if (",，;；".indexOf(raw.charAt(j)) >= 0) i = j + 1;
            while (i < raw.length() && Character.isWhitespace(raw.charAt(i))) i++;
            if (raw.substring(i).contains(" ")) return options(raw.lastIndexOf(' ') + 1, COUNTS);
            return dynamic(i, MATERIAL);
        }
        int start = raw.lastIndexOf(' ') + 1;
        String[] args = lower.split("\\s+", -1);
        int n = args.length - 1;
        String op = args[0];
        if (this == JOB) {
            if (n == 0) return options(start, "mine stock deposit sort home list stored work +15");
            if (op.matches("\\+\\d+|\\d{1,2}:\\d{2}")) {
                int at = raw.length() - raw.substring(op.length()).stripLeading().length();
                // A schedule can only prefix one job.
                if (args[1].startsWith("+") || args[1].contains(":")) return options(start, "");
                return shift(at, JOB.parse(raw.substring(at)));
            }
            if (op.equals("mine") && n == 1) return options(start, "10 15 30 60");
            if (Set.of("list", "stored", "work").contains(op)) {
                int at = raw.length() - raw.substring(op.length()).stripLeading().length();
                return shift(at, (op.equals("work") ? WORK : LIST).parse(raw.substring(at)));
            }
        }
        if (this == WORK) {
            if (n == 0) return options(start, "farm timber tunnel road fill breed haul");
            if (n == 3 && Set.of("road", "fill", "breed", "haul").contains(op))
                return dynamic(start, ITEM_ID);
            if (n == 4 && (op.equals("farm") || op.equals("timber")))
                return options(start, "true false");
        }
        if (this == ITEM) {
            if (n == 0) return dynamic(start, ITEM_ID);
            if (n == 1) return options(start, COUNTS);
            if (n == 2 && (op.equals("moss_block") || op.equals("minecraft:moss_block")))
                return options(start, "plot");
        }
        if (this == DEPOT) {
            if (n == 0) return options(start, WAREHOUSE);
            if (n == 1)
                return switch (op) {
                    case "expand", "build" -> options(start, "auto forward left right");
                    case "auto" -> options(start, "on off");
                    case "zone", "assign" -> dynamic(start, RULE);
                    case "unregister" -> dynamic(start, EXTERNAL);
                    case "get", "put", "reserve", "search", "locate" -> dynamic(start, ITEM_ID);
                    case "plan", "resize" -> options(start, "1 2 3 4 5 6 7 8 9 10");
                    default -> options(start, "");
                };
            if (n == 2)
                return switch (op) {
                    case "zone", "assign" -> dynamic(start, SHELF);
                    case "plan", "resize" -> options(start, "0 1 2 3");
                    case "get", "put" -> options(start, COUNTS);
                    case "reserve" -> options(start, "0 " + COUNTS);
                    default -> options(start, "");
                };
        }
        return options(start, "");
    }

    private static Part shift(int n, Part part) {
        return new Part(n + part.start, part.kind, part.names);
    }

    static boolean matches(String id, String fragment) {
        String key = id.toLowerCase(Locale.ROOT);
        return key.startsWith(fragment)
                || !fragment.contains(":")
                        && !fragment.startsWith("#")
                        && key.indexOf(':') >= 0
                        && key.startsWith(fragment, key.indexOf(':') + 1);
    }

    private Stream<String> values(String prefix) {
        if (Minecraft.getInstance().player == null) return Stream.empty();
        if (this == PROFILE || this == TARGET || this == SHELF || this == EXTERNAL) {
            var profile = AutomationController.INSTANCE.currentProfile();
            if (this == TARGET) return profile.oreTargets.stream();
            if (this == PROFILE)
                return MiningProfileStore.list(profile.dimension).stream().map(p -> p.name);
            var mc = Minecraft.getInstance();
            return DepotBook.bind(profile)
                    .bins(RunPlan.location(mc, profile.supplyPosition))
                    .stream()
                    .filter(b -> !b.buffer && (this != EXTERNAL || b.code.startsWith("S-")))
                    .map(b -> b.code);
        }
        if (this == BLOCK) {
            if (prefix.startsWith("#"))
                return ForgeRegistries.BLOCKS.tags().getTagNames().map(t -> "#" + t.location());
            return ForgeRegistries.BLOCKS.getKeys().stream()
                    .map(Object::toString)
                    .filter(k -> !k.equals("minecraft:air"));
        }
        if (this == RULE && prefix.startsWith("@"))
            return ForgeRegistries.ITEMS.getKeys().stream()
                    .map(k -> "@" + k.getNamespace())
                    .distinct();
        if ((this == RULE || this == MATERIAL) && prefix.startsWith("#"))
            return ForgeRegistries.ITEMS.tags().getTagNames().map(t -> "#" + t.location());
        var ids =
                ForgeRegistries.ITEMS.getKeys().stream()
                        .map(Object::toString)
                        .filter(k -> !k.equals("minecraft:air"));
        return this == RULE
                ? Stream.concat(Stream.of("auto", "#forge:ingots", "@minecraft"), ids)
                : ids;
    }

    CompletableFuture<Suggestions> complete(SuggestionsBuilder base) {
        var part = parse(base.getRemaining());
        var output = base.createOffset(base.getStart() + part.start());
        String prefix = output.getRemainingLowerCase();
        try {
            var entries = part.kind() == NONE ? part.names().stream() : part.kind().values(prefix);
            entries.filter(word -> matches(word, prefix)).limit(64).forEach(output::suggest);
        } catch (TaskFailure unavailable) {
            // Offline/missing profiles have no suggestions and must not interrupt command entry.
        }
        return output.buildFuture();
    }
}

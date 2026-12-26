package com.example.orepilot.client;

import static com.example.orepilot.client.FieldSpec.Kind.*;
import static com.example.orepilot.client.OreSurvey.*;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;

final class FieldSetup {
    static int size(FieldSpec.Kind k) {
        return switch (k) {
            case ROAD, TUNNEL -> 12;
            case FILL -> 3;
            case HAUL -> 1;
            default -> 10;
        };
    }

    static int amount(FieldSpec.Kind k) {
        return switch (k) {
            case BREED -> 2;
            case HAUL -> 64;
            case TIMBER -> 4;
            default -> 32;
        };
    }

    static String material(FieldSpec.Kind k) {
        return switch (k) {
            case ROAD -> "minecraft:cobblestone";
            case FILL -> "minecraft:dirt";
            case HAUL -> held();
            default -> "";
        };
    }

    static String held() {
        var stack = Minecraft.getInstance().player.getMainHandItem();
        return stack.isEmpty() ? "" : RecipeCatalog.id(stack);
    }

    static FieldSpec make(FieldSpec.Kind kind, int size, int amount, String item, boolean replant) {
        var p = Minecraft.getInstance().player;
        var profile = AutomationController.INSTANCE.currentProfile();
        if (item == null || item.equals("-")) item = "";
        if (kind.needsItem() || kind == BREED && !item.isBlank()) {
            var key =
                    Targets.id(item)
                            .filter(ForgeRegistries.ITEMS::containsKey)
                            .orElseThrow(() -> TaskFailure.pause("field_item"));
            if (ForgeRegistries.ITEMS.getValue(key) == Items.AIR)
                throw TaskFailure.pause("field_item");
            item = key.toString();
        } else item = "";
        var from =
                PositionCodec.decode(profile.supplyPosition)
                        .map(WorldPosition::blockPos)
                        .orElse(null);
        var to =
                PositionCodec.decode(profile.chestPosition)
                        .map(WorldPosition::blockPos)
                        .orElse(null);
        if (kind == HAUL && (from == null || to == null || from.equals(to)))
            throw TaskFailure.pause("haul_chests");
        return new FieldSpec(
                kind,
                point(p.blockPosition()),
                p.getDirection().getStepX(),
                p.getDirection().getStepZ(),
                kind == HAUL ? 1 : size,
                amount,
                item,
                from == null ? null : point(from),
                to == null ? null : point(to),
                replant);
    }

    static FieldSpec parse(String raw) {
        String[] args = raw.strip().split("\\s+");
        var kind = FieldSpec.Kind.valueOf(args[0].toUpperCase(Locale.ROOT));
        if (args.length > 5) throw new IllegalArgumentException();
        int distance = args.length > 1 ? Integer.parseInt(args[1]) : size(kind);
        int count = args.length > 2 ? Integer.parseInt(args[2]) : amount(kind);
        String item = args.length > 3 ? args[3] : material(kind);
        boolean replant = args.length < 5 || !args[4].equalsIgnoreCase("false");
        return make(kind, distance, count, item, replant);
    }

    static void execute(String raw) {
        try {
            AutomationController.INSTANCE.field(parse(raw));
        } catch (TaskFailure e) {
            ProfileActions.notifyPlayer(e.reason);
        } catch (IllegalArgumentException e) {
            ProfileActions.notifyPlayer(Component.translatable("error.orepilot.field_invalid"));
        }
    }

    private FieldSetup() {}
}

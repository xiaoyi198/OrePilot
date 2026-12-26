package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.*;
import static com.example.orepilot.client.ProfileActions.notifyPlayer;

import com.example.orepilot.client.DepotLayout.Expansion;
import com.example.orepilot.client.DepotTask.Action;
import com.example.orepilot.client.TunnelPlanner.Point;
import com.example.orepilot.config.MiningProfileStore;

import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.TagKey;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

final class DepotActions {
    static Component execute(String raw) {
        try {
            handle(raw.strip().toLowerCase(Locale.ROOT).split("\\s+"));
        } catch (TaskFailure failure) {
            notifyPlayer(failure.reason);
            return failure.reason;
        } catch (IllegalArgumentException | IndexOutOfBoundsException invalid) {
            var help = Component.translatable("error.orepilot.depot_usage");
            notifyPlayer(help);
            return help;
        }
        return null;
    }

    private static int amount(String raw, int min, int max) {
        int n = Integer.parseInt(raw);
        if (n < min || n > max) throw new IllegalArgumentException();
        return n;
    }

    static String id(String raw) {
        var key =
                Targets.id(raw)
                        .filter(ForgeRegistries.ITEMS::containsKey)
                        .filter(k -> !k.toString().equals("minecraft:air"));
        return key.orElseThrow(() -> TaskFailure.pause("missing_item", raw)).toString();
    }

    private static String zone(String name) {
        if (name.equals("auto")) return "";
        if (name.startsWith("#")) {
            var key = Targets.id(name.substring(1)).orElseThrow(IllegalArgumentException::new);
            if (!ForgeRegistries.ITEMS.tags().isKnownTagName(TagKey.create(Registries.ITEM, key)))
                throw TaskFailure.pause("missing_item", name);
            return "#" + key;
        }
        if (name.matches("@[a-z0-9_.-]+")) return name;
        return "=" + id(name.startsWith("=") ? name.substring(1) : name);
    }

    static void setRule(DepotBook book, DepotState.Bin bin, String value) {
        if (AutomationController.INSTANCE.running()) throw TaskFailure.pause("queue_active");
        var supply =
                RunPlan.location(
                        Minecraft.getInstance(),
                        AutomationController.INSTANCE.currentProfile().supplyPosition);
        if (bin == null || bin.buffer || !book.bins(supply).contains(bin))
            throw TaskFailure.pause("depot_locked");
        book.verify(bin);
        String parsed = zone(value.trim().toLowerCase(Locale.ROOT));
        bin.zone = parsed;
        bin.pinned = !parsed.isBlank();
        book.save();
    }

    static Component status(DepotBook book, List<DepotState.Bin> bins) {
        var d = book.depot();
        int total = 0, free = 0;
        for (var bin : bins)
            if (!bin.buffer) {
                total += bin.slots;
                free += bin.free;
            }
        var msg =
                Component.translatable(
                        "message.orepilot.depot_status",
                        bins.size(),
                        free,
                        total,
                        DepotIndex.percent(bins));
        if (d.layout != null) {
            msg.append("  " + d.units.size() + "/" + d.layout.limit());
            if (d.pending != null)
                msg.append(
                        " · "
                                + d.layout.label(d.pending.index)
                                + " "
                                + d.pending.cursor
                                + "/"
                                + d.layout.phase(d.pending.index).parts().size());
        }
        return msg;
    }

    static Point target(Minecraft mc) {
        if (mc.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK
                && hit.getLocation().distanceTo(mc.player.getEyePosition())
                        <= mc.player.getBlockReach() + 0.05
                && StorageManager.isStorageBlock(mc.level, hit.getBlockPos()))
            return point(hit.getBlockPos());
        throw new TaskFailure(Component.translatable("message.orepilot.target_storage"));
    }

    static DepotLayout preview(Minecraft mc, int bays, int lanes) {
        var dir = mc.player.getDirection();
        return new DepotLayout(
                point(mc.player.blockPosition()), dir.getStepX(), dir.getStepZ(), bays, lanes);
    }

    private static void handle(String[] a) {
        var mc = Minecraft.getInstance();
        var control = AutomationController.INSTANCE;
        if (mc.player == null || mc.level == null) throw TaskFailure.pause("world");
        var profile = control.currentProfile();
        var book = DepotBook.bind(profile);
        var d = book.depot();
        var bins = book.bins(RunPlan.location(mc, profile.supplyPosition));
        if (control.running() && !Set.of("status", "search").contains(a[0]))
            throw TaskFailure.pause("queue_active");
        if (a[0].equals("plan") && book.anyShipment()) throw TaskFailure.pause("depot_resume_sort");
        switch (a[0]) {
            case "plan" -> {
                if (a.length > 3) throw new IllegalArgumentException();
                var layout =
                        preview(
                                mc,
                                a.length > 1 ? amount(a[1], 1, DepotLayout.MAX_BAYS) : 4,
                                a.length > 2 ? amount(a[2], 0, DepotLayout.MAX_LANES) : 1);
                if (!layout.equals(d.layout)) {
                    var obstacle = new DepotSite(mc, book, layout).conflict(layout.phase(0), null);
                    if (obstacle.isPresent())
                        throw TaskFailure.pause(
                                "depot_obstacle", pos(obstacle.get()).toShortString());
                }
                if (profile.homePosition.isBlank()) control.setHome();
                book.plan(profile, layout);
                MiningProfileStore.save();
                notifyPlayer(
                        Component.translatable(
                                "message.orepilot.depot_plan",
                                layout.width(),
                                layout.length(),
                                2 * layout.lanes() + 1,
                                layout.limit() * 324,
                                pos(layout.entrance()).toShortString()));
                return;
            }
            case "resize" -> {
                if (d.layout == null) throw TaskFailure.pause("depot_plan");
                d.resize(
                        amount(a[1], 1, DepotLayout.MAX_BAYS),
                        amount(a[2], 0, DepotLayout.MAX_LANES));
            }
            case "use", "recover" -> {
                if (a.length != 1) throw new IllegalArgumentException();
                book.select(
                        profile,
                        PositionCodec.encode(mc.level, mc.player.blockPosition()),
                        a[0].equals("recover"));
                MiningProfileStore.save();
                notifyPlayer(status(book, book.bins(RunPlan.location(mc, profile.supplyPosition))));
                return;
            }
            case "unregister" -> {
                if (a.length != 2) throw TaskFailure.pause("depot_external");
                book.unregister(profile, a[1]);
                MiningProfileStore.save();
                notifyPlayer(
                        Component.translatable(
                                "message.orepilot.depot_unregistered",
                                a[1].toUpperCase(Locale.ROOT)));
                return;
            }
            case "status" -> {
                notifyPlayer(status(book, bins));
                return;
            }
            case "register" -> {
                control.setChest();
                return;
            }
            case "lock", "unlock" -> book.lock(target(mc), a[0].equals("lock"));
            case "protect" -> book.protect(point(mc.player.blockPosition()), amount(a[1], 0, 64));
            case "unprotect" -> book.protect(point(mc.player.blockPosition()), -1);
            case "auto" -> {
                if (!Set.of("on", "off").contains(a[1])) throw new IllegalArgumentException();
                d.automatic = a[1].equals("on");
            }
            case "reserve" -> {
                String id = id(a[1]);
                int count = amount(a[2], 0, 1000000);
                if (count == 0) d.reserves.remove(id);
                else d.reserves.put(id, count);
            }
            case "zone", "assign" -> {
                if (a.length < 2 || a.length > 3) throw new IllegalArgumentException();
                var bin =
                        a.length == 2
                                ? d.find(target(mc))
                                : bins.stream()
                                        .filter(b -> b.code.equalsIgnoreCase(a[2]))
                                        .findFirst()
                                        .orElse(null);
                setRule(book, bin, a[1]);
                notifyPlayer(Component.translatable("message.orepilot.config_saved"));
                return;
            }
            case "search" -> {
                String id = id(a[1]);
                var results = DepotIndex.search(bins, id);
                if (results.isEmpty())
                    notifyPlayer(Component.translatable("message.orepilot.depot_empty"));
                for (var bin : results.stream().limit(8).toList())
                    notifyPlayer(
                            Component.literal(
                                    bin.code
                                            + " · "
                                            + pos(bin.at).toShortString()
                                            + " × "
                                            + bin.quantity(id)));
                return;
            }
            case "build", "expand", "sort", "scan", "get", "put", "locate" -> {
                Action action =
                        a[0].equals("expand")
                                ? Action.BUILD
                                : Action.valueOf(a[0].toUpperCase(Locale.ROOT));
                Expansion dir =
                        action == Action.BUILD && a.length > 1
                                ? Expansion.valueOf(a[1].toUpperCase(Locale.ROOT))
                                : Expansion.AUTO;
                String id =
                        action == Action.GET || action == Action.PUT || action == Action.LOCATE
                                ? id(a[1])
                                : "";
                int n =
                        (action == Action.GET || action == Action.PUT) && a.length > 2
                                ? amount(a[2], 1, 2304)
                                : 1;
                control.depot(new DepotTask.Request(action, dir, id, n));
                return;
            }
            default -> throw new IllegalArgumentException();
        }
        book.save();
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    private DepotActions() {}
}

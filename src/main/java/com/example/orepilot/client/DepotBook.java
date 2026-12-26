package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.*;

import com.example.orepilot.client.DepotState.*;
import com.example.orepilot.client.TunnelPlanner.Point;
import com.example.orepilot.config.MiningProfile;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.properties.ChestType;

import java.nio.file.Path;
import java.util.*;

/** One local file per world and dimension. All warehouse memberships are explicit. */
final class DepotBook {
    private static DepotBook current;
    private transient Path path;
    private transient Set<Point> supplies = Set.of();
    private transient DepotState active;
    private final Map<String, DepotState> depots = new LinkedHashMap<>();
    private final List<Zone> zones = new ArrayList<>();
    private final Set<Point> locked = new HashSet<>();

    static DepotBook bind(MiningProfile profile) {
        var world = AutomationController.INSTANCE.world();
        if (world == null) throw TaskFailure.pause("world");
        Path file = WorldFiles.path("depots", world, profile.dimension, "warehouses");
        if (current == null || !file.equals(current.path)) {
            var loaded = WorldFiles.read(file, DepotBook.class, DepotBook::new);
            loaded.path = file;
            DepotJournal.read(file)
                    .ifPresent(
                            journal -> {
                                var destination = loaded.depots.get(journal.origin());
                                if (destination == null
                                        || journal.freight().values().stream()
                                                .anyMatch(t -> destination.find(t.to()) == null))
                                    throw TaskFailure.pause(
                                            "profile_io", file.getFileName().toString());
                                destination.freight = new LinkedHashMap<>(journal.freight());
                            });
            current = loaded;
        }
        String key = profile.depotOrigin.isBlank() ? profile.homePosition : profile.depotOrigin;
        current.active = current.depots.computeIfAbsent(key, k -> new DepotState());
        var reserved = new HashSet<Point>();
        for (var other : com.example.orepilot.config.MiningProfileStore.list(profile.dimension))
            PositionCodec.decode(other.supplyPosition)
                    .filter(v -> v.isIn(Minecraft.getInstance().level))
                    .ifPresent(v -> reserved.add(point(v.blockPos())));
        current.supplies = Set.copyOf(reserved);
        return current;
    }

    static void reset() {
        current = null;
    }

    boolean otherShipment() {
        return depots.values().stream().anyMatch(d -> d != active && d.inTransit());
    }

    boolean anyShipment() {
        return active.inTransit() || otherShipment();
    }

    static boolean carrying(int slot) {
        return current != null
                && current.depots.values().stream().anyMatch(d -> d.freight.containsKey(slot));
    }

    static boolean carrying(net.minecraft.world.item.ItemStack stack) {
        if (current == null || current.active == null || !current.anyShipment() || stack.isEmpty())
            return false;
        var p = Minecraft.getInstance().player;
        if (p == null) return false;
        for (var depot : current.depots.values())
            for (int index : depot.freight.keySet())
                if (p.getInventory().getItem(index) == stack) return true;
        return false;
    }

    static boolean protectedBlock(BlockPos at) {
        if (current == null) return false;
        var p = point(at);
        if (current.locked.contains(p) || current.zoned(p) || current.supplies.contains(p))
            return true;
        for (var depot : current.depots.values()) {
            if (depot.layout != null && depot.layout.inside(p)) return true;
            if (depot.find(p) != null || p.equals(depot.supply) || p.equals(depot.bench))
                return true;
        }
        return false;
    }

    static boolean nearProtected(BlockPos from, BlockPos to) {
        if (current == null) return false;
        var a = net.minecraft.world.phys.Vec3.atCenterOf(from);
        var b = net.minecraft.world.phys.Vec3.atCenterOf(to);
        for (var zone : current.zones) {
            var bounds =
                    new net.minecraft.world.phys.AABB(pos(zone.center()))
                            .inflate(zone.radius() + 5);
            if (bounds.contains(a) || bounds.contains(b) || bounds.clip(a, b).isPresent())
                return true;
        }
        for (var depot : current.depots.values())
            if (depot.layout != null) {
                var layout = depot.layout;
                var min = pos(layout.at(-1 - layout.lanes() * DepotLayout.STRIDE, -1, 0));
                var max =
                        pos(layout.at(2 + layout.lanes() * DepotLayout.STRIDE, 5, layout.length()));
                var bounds =
                        new net.minecraft.world.phys.AABB(min)
                                .minmax(new net.minecraft.world.phys.AABB(max))
                                .inflate(5);
                if (bounds.contains(a) || bounds.contains(b) || bounds.clip(a, b).isPresent())
                    return true;
            }
        return false;
    }

    boolean zoned(Point p) {
        if (p == null) return false;
        for (var zone : zones) if (zone.contains(p)) return true;
        return false;
    }

    boolean forbidden(Point p, DepotState own) {
        if (zoned(p) || locked.contains(p) || supplies.contains(p)) return true;
        for (var depot : depots.values())
            if (depot != own
                    && (depot.layout != null && depot.layout.inside(p)
                            || depot.find(p) != null
                            || p.equals(depot.supply))) return true;
        return false;
    }

    void protect(Point center, int radius) {
        if (radius < 0) zones.removeIf(z -> z.contains(center));
        else if (!zones.contains(new Zone(center, radius))) zones.add(new Zone(center, radius));
        save();
    }

    static void checkAccess(BlockPos at) {
        if (current == null) return;
        var p = point(at);
        if (current.locked.contains(p) || current.zoned(p)) throw TaskFailure.pause("depot_locked");
        var level = Minecraft.getInstance().level;
        if (!level.hasChunkAt(at)) return;
        var linked = current.mate(p);
        if (level.getBlockState(at).is(Blocks.TRAPPED_CHEST)
                || linked != null && (current.locked.contains(linked) || current.zoned(linked)))
            throw TaskFailure.pause("depot_locked");
    }

    void lock(Point target, boolean lock) {
        Point other = mate(target);
        for (Point p : new Point[] {target, other}) {
            if (p == null) continue;
            if (lock) locked.add(p);
            else locked.remove(p);
            for (var depot : depots.values()) {
                var bin = depot.find(p);
                if (bin != null) {
                    bin.locked = lock;
                    bin.checked = 0;
                }
            }
        }
        save();
    }

    boolean unavailable(Point p) {
        if (p == null) return false;
        if (locked.contains(p) || zoned(p) || supplies.contains(p)) return true;
        for (var depot : depots.values()) if (p.equals(depot.supply)) return true;
        return false;
    }

    DepotState depot() {
        return active;
    }

    void plan(MiningProfile profile, DepotLayout layout) {
        String origin = PositionCodec.encode(Minecraft.getInstance().level, pos(layout.entrance()));
        var previous = depots.get(origin);
        if (previous != null && previous.layout != null) {
            if (!layout.equals(previous.layout)) throw TaskFailure.pause("depot_frozen");
            active = previous;
        } else {
            if (active.layout != null) active = new DepotState();
            if (previous != null) active = previous;
            DepotState selected = active;
            depots.values().removeIf(d -> d == selected);
            depots.put(origin, active);
            active.layout = layout;
        }
        profile.depotOrigin = origin;
        save();
    }

    void select(MiningProfile profile, String origin, boolean resume) {
        if (resume)
            origin =
                    depots.entrySet().stream()
                            .filter(e -> e.getValue().inTransit())
                            .map(Map.Entry::getKey)
                            .findFirst()
                            .orElseThrow(() -> TaskFailure.pause("depot_no_shipment"));
        var next = depots.get(origin);
        if (next == null || next.layout == null && next.bins.isEmpty())
            throw TaskFailure.pause("depot_no_entry");
        if (anyShipment() && !next.inTransit()) throw TaskFailure.pause("depot_resume_sort");
        var level = Minecraft.getInstance().level;
        if (next != active) {
            if (active.supply != null
                    && profile.supplyPosition.equals(
                            PositionCodec.encode(level, pos(active.supply))))
                profile.supplyPosition = "";
            if (active.bench != null
                    && profile.craftingPosition.equals(
                            PositionCodec.encode(level, pos(active.bench))))
                profile.craftingPosition = "";
            if (next.supply != null && profile.supplyPosition.isBlank())
                profile.supplyPosition = PositionCodec.encode(level, pos(next.supply));
            if (next.bench != null && profile.craftingPosition.isBlank())
                profile.craftingPosition = PositionCodec.encode(level, pos(next.bench));
        }
        active = next;
        profile.depotOrigin = origin;
        updatePrimary(profile);
    }

    void updatePrimary(MiningProfile profile) {
        var mc = Minecraft.getInstance();
        var current =
                PositionCodec.decode(profile.chestPosition)
                        .map(p -> point(p.blockPos()))
                        .orElse(null);
        var choices = bins(RunPlan.location(mc, profile.supplyPosition));
        var primary =
                choices.stream()
                        .filter(b -> b.includes(current))
                        .findFirst()
                        .orElse(choices.isEmpty() ? null : choices.get(0));
        profile.registeredChest = primary != null;
        profile.chestPosition =
                primary == null ? "" : PositionCodec.encode(mc.level, pos(primary.at));
    }

    void unregister(MiningProfile profile, String code) {
        if (anyShipment()) throw TaskFailure.pause("depot_resume_sort");
        var bin =
                active.bins.stream()
                        .filter(b -> b.code.startsWith("S-") && b.code.equalsIgnoreCase(code))
                        .findFirst()
                        .orElseThrow(() -> TaskFailure.pause("depot_external"));
        active.bins.remove(bin);
        save();
        updatePrimary(profile);
    }

    Point mate(Point p) {
        var state = Minecraft.getInstance().level.getBlockState(pos(p));
        if (!(state.getBlock() instanceof ChestBlock)
                || state.getValue(ChestBlock.TYPE) == ChestType.SINGLE) return null;
        return point(pos(p).relative(ChestBlock.getConnectedDirection(state)));
    }

    Bin register(Point target, String code, boolean buffer) {
        var level = Minecraft.getInstance().level;
        var p = point(StorageManager.canonical(level, pos(target)));
        var mate = mate(p);
        if (!StorageManager.isStorageBlock(level, pos(p))
                || unavailable(p)
                || unavailable(mate)
                || level.getBlockState(pos(p)).is(Blocks.TRAPPED_CHEST))
            throw TaskFailure.pause("depot_locked");
        for (var d : depots.values())
            if (d != active && (d.find(p) != null || d.find(mate) != null))
                throw TaskFailure.pause("depot_locked");
        var bin = active.find(p);
        if (bin == null && mate != null && active.find(mate) != null) {
            bin = active.find(mate);
            if (!bin.code.startsWith("S-"))
                throw TaskFailure.pause("depot_changed", pos(p).toShortString());
            bin.at = p;
            bin.mate = mate;
        }
        if (bin == null) {
            if (active.bins.stream().filter(b -> b.code.startsWith("S-")).count() >= 128)
                throw TaskFailure.pause("depot_limit");
            if (code.isBlank()) {
                var ids = new HashSet<String>();
                active.bins.forEach(b -> ids.add(b.code));
                for (int i = 1; i <= 128; i++)
                    if (!ids.contains("S-" + i)) {
                        code = "S-" + i;
                        break;
                    }
            }
            bin = new Bin(p, mate, code, buffer);
            active.bins.add(bin);
        } else if (!Objects.equals(mate, bin.mate)) {
            if (!bin.code.startsWith("S-"))
                throw TaskFailure.pause("depot_changed", pos(p).toShortString());
            bin.mate = mate;
        }
        bin.checked = 0;
        return bin;
    }

    List<Bin> bins(BlockPos supply) {
        Point excluded = supply == null ? null : point(supply);
        var seen = new HashSet<Point>();
        List<Bin> result = new ArrayList<>();
        for (var b : active.bins) {
            if (unavailable(b.at)
                    || unavailable(b.mate)
                    || b.locked
                    || b.includes(excluded)
                    || seen.contains(b.at)
                    || b.mate != null && seen.contains(b.mate)) continue;
            seen.add(b.at);
            if (b.mate != null) seen.add(b.mate);
            result.add(b);
        }
        return result;
    }

    void verify(Bin bin) {
        var level = Minecraft.getInstance().level;
        var at = pos(bin.at);
        if (bin.locked || unavailable(bin.at) || unavailable(bin.mate))
            throw TaskFailure.pause("depot_locked");
        if (!level.hasChunkAt(at)) return;
        if (!StorageManager.isStorageBlock(level, at)
                || !Objects.equals(bin.mate, mate(bin.at))
                || level.getBlockState(at).is(Blocks.TRAPPED_CHEST))
            throw TaskFailure.pause("depot_changed", at.toShortString());
        for (var p : new Point[] {bin.at, bin.mate})
            if (p != null) {
                var a = pos(p);
                if (level.getBlockState(a).getBlock() instanceof ChestBlock
                        && level.getBlockState(a.above()).isRedstoneConductor(level, a.above()))
                    throw TaskFailure.pause("depot_lid", a.toShortString());
            }
    }

    void checkpoint(DepotState depot) {
        if (depot != active || otherShipment()) throw TaskFailure.pause("depot_resume_sort");
        if (!depot.inTransit()) {
            save();
            try {
                DepotJournal.clear(path);
            } catch (java.io.IOException failed) {
                throw TaskFailure.pause("profile_io", path.getFileName().toString());
            }
            return;
        }
        String key =
                depots.entrySet().stream()
                        .filter(e -> e.getValue() == depot)
                        .map(Map.Entry::getKey)
                        .findFirst()
                        .orElseThrow(() -> TaskFailure.pause("depot_locked"));
        if (!new DepotJournal(key, depot.freight).save(path))
            throw TaskFailure.pause("profile_io", path.getFileName().toString());
    }

    void save() {
        if (!WorldFiles.write(path, this))
            throw TaskFailure.pause("profile_io", path.getFileName().toString());
    }
}

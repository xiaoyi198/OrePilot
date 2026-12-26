package com.example.orepilot.client;

import com.example.orepilot.client.DepotBalance.Move;
import com.example.orepilot.client.DepotState.Bin;
import com.example.orepilot.client.DepotState.Transit;
import com.example.orepilot.client.TunnelPlanner.Point;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/** Multiple destinations may share one trip. Keep the player's initial count below each parcel. */
final class DepotSort {
    private final DepotIO io;
    private final boolean overflowOnly;
    private final Map<Integer, Transit> freight;
    private final Map<Bin, List<Move>> routes = new LinkedHashMap<>();
    private boolean planned, delivering;
    private final Set<Bin> stops = new LinkedHashSet<>();
    private Bin selected;
    private int trips, passes;
    int moved;

    DepotSort(DepotIO io, boolean overflowOnly) {
        this.io = io;
        this.overflowOnly = overflowOnly;
        freight = io.depot.freight;
        if (!freight.isEmpty()) {
            reconcile(true);
            if (!freight.isEmpty()) beginDelivery();
            else io.access.log.shipmentDone();
        }
    }

    private Bin known(Point at) {
        var found = io.depot.find(at);
        if (found == null || !io.bins.contains(found)) throw TaskFailure.pause("depot_locked");
        return found;
    }

    /** A crash may have happened on either side of an acknowledged click. Never repeat a debit. */
    private void reconcile(boolean recovery) {
        var inv = io.mc.player.getInventory();
        for (var t : new ArrayList<>(freight.values())) {
            if (t.slot() < 0 || t.slot() >= inv.items.size())
                throw TaskFailure.pause("depot_exchange");
            var held = inv.getItem(t.slot());
            if (!held.isEmpty() && !t.stack().same(DepotIO.key(held)))
                throw TaskFailure.pause("depot_exchange");
            int n = held.getCount() - t.baseline();
            if (n < 0
                    || n > t.stack().count()
                    || !recovery && !delivering && n != t.stack().count())
                throw TaskFailure.pause("depot_exchange");
            if (n == 0) freight.remove(t.slot());
            else if (n != t.stack().count())
                freight.put(
                        t.slot(),
                        new Transit(t.from(), t.to(), t.slot(), t.stack().size(n), t.baseline()));
        }
        io.book.checkpoint(io.depot);
    }

    private void plan() {
        if (overflowOnly) DepotBalance.classify(io.bins);
        else DepotZones.assign(io.bins);
        for (var m : DepotBalance.route(io.bins, overflowOnly))
            routes.computeIfAbsent(m.from(), k -> new ArrayList<>()).add(m);
        passes++;
        planned = true;
        io.book.save();
    }

    private boolean space(Move m) {
        var inv = io.mc.player.getInventory();
        if (inv.getFreeSlot() >= 0) return true;
        for (int i = 0; i < inv.items.size(); i++) {
            var s = inv.getItem(i);
            if (s.getCount() >= s.getMaxStackSize() || !m.stack().same(DepotIO.key(s))) continue;
            var t = freight.get(i);
            if (t == null || m.to().includes(t.to())) return true;
        }
        return false;
    }

    private Slot carrier(AbstractContainerMenu menu, ItemStack item, Bin destination, int left) {
        var inv = io.mc.player.getInventory();
        Slot best = null;
        int lowest = Integer.MAX_VALUE;
        for (var s : menu.slots) {
            if (!s.isActive()
                    || s.container != inv
                    || !s.mayPlace(item)
                    || s.getContainerSlot() >= 36) continue;
            var t = freight.get(s.getContainerSlot());
            if (t != null && !destination.includes(t.to())) continue;
            if (s.hasItem() && !ItemStack.isSameItemSameTags(s.getItem(), item)) continue;
            int rank =
                    DepotTrips.fit(
                            Math.min(item.getCount(), left),
                            s.getItem().getCount(),
                            s.getMaxStackSize(item),
                            s.getContainerSlot() < 9);
            if (rank < lowest) {
                lowest = rank;
                best = s;
            }
        }
        return best;
    }

    private boolean load(AbstractContainerMenu menu) {
        var work = routes.get(selected);
        for (int i = 0; i < work.size() && io.room(); ) {
            var m = work.get(i);
            if (!stops.contains(m.to())) {
                i++;
                continue;
            }
            int left = m.count();
            // Pair an existing partial stack with the source's remainder first. This avoids
            // splitting a full stack, then revisiting its leftover after a batch boundary.
            var sources =
                    menu.slots.stream()
                            .filter(
                                    src ->
                                            io.chest(src)
                                                    && src.hasItem()
                                                    && src.mayPickup(io.mc.player)
                                                    && DepotIO.key(src.getItem()).same(m.stack()))
                            .sorted(Comparator.comparingInt(src -> src.getItem().getCount()))
                            .toList();
            if (sources.isEmpty()) throw TaskFailure.pause("depot_exchange");
            for (var src : sources) {
                while (left > 0 && src.hasItem() && io.room()) {
                    var into = carrier(menu, src.getItem(), m.to(), left);
                    if (into == null) break;
                    int slot = into.getContainerSlot(), base = into.getItem().getCount();
                    var prev = freight.get(slot);
                    int n =
                            ContainerTransfer.transferSize(
                                    src.getItem().getCount(),
                                    into.getMaxStackSize(src.getItem()) - base,
                                    left);
                    if (n < 1) throw TaskFailure.pause("depot_exchange");
                    int prior = prev == null ? base : prev.baseline();
                    freight.put(
                            slot,
                            new Transit(
                                    selected.at,
                                    m.to().at,
                                    slot,
                                    m.stack().size(n + base - prior),
                                    prior));
                    io.book.checkpoint(io.depot);
                    if (io.start(menu, src, into, n) != n)
                        throw TaskFailure.pause("depot_exchange");
                    left -= n;
                }
                if (left == 0 || !io.room()) break;
            }
            if (left == 0) work.remove(i);
            else work.set(i++, new Move(selected, m.to(), m.stack(), left));
        }
        if (work.isEmpty()) routes.remove(selected);
        if (!io.moving()) {
            if (freight.isEmpty()) throw TaskFailure.pause("no_room");
            beginDelivery();
        }
        return false;
    }

    private void beginDelivery() {
        delivering = true;
        stops.clear();
        selected = null;
        trips++;
        io.access.log.shipment(
                freight.size(), freight.values().stream().mapToInt(t -> t.stack().count()).sum());
        com.example.orepilot.OrePilot.LOGGER.debug(
                "Stock trip {} · {} slots · {} items · {} destinations",
                trips,
                freight.size(),
                freight.values().stream().mapToInt(t -> t.stack().count()).sum(),
                freight.values().stream().map(Transit::to).distinct().count());
    }

    private boolean unload(AbstractContainerMenu menu) {
        for (var t : freight.values()) {
            if (!selected.includes(t.to())) continue;
            var cargo = io.mc.player.getInventory().getItem(t.slot());
            if (cargo.isEmpty()
                    || !t.stack().same(DepotIO.key(cargo))
                    || cargo.getCount() != t.stack().count() + t.baseline()
                    || !DepotIndex.accepts(selected, t.stack()))
                throw TaskFailure.pause("depot_exchange");
            var source =
                    menu.slots.stream()
                            .filter(
                                    s ->
                                            s.container == io.mc.player.getInventory()
                                                    && s.getContainerSlot() == t.slot())
                            .findFirst()
                            .orElseThrow(() -> TaskFailure.pause("depot_exchange"));
            int remaining = t.stack().count();
            while (remaining > 0 && io.room()) {
                var target = io.findTarget(menu, source.getItem(), false);
                if (target == null)
                    throw TaskFailure.pause("depot_transit", selected.code, t.slot() + 1);
                remaining -= io.send(menu, source, target, remaining, t.baseline() == 0);
            }
            if (!io.room()) break;
        }
        if (!io.moving()) throw TaskFailure.pause("depot_exchange");
        return false;
    }

    boolean tick() {
        return tick(false);
    }

    // Deliver journaled cargo before a full scan. Plan new routes only from the subsequent survey.
    boolean drain() {
        return tick(true);
    }

    private boolean tick(boolean recoveryOnly) {
        if (io.moving()) {
            int n = io.confirm();
            if (n == 0) return false;
            if (delivering) {
                moved += n;
                io.access.log.sorted += n;
            }
            reconcile(false);
            selected = null;
        }
        if (delivering && freight.isEmpty()) {
            io.access.log.shipmentDone();
            delivering = false;
        }
        if (recoveryOnly && !delivering) return true;
        if (!planned && !delivering) plan();
        var here = OreSurvey.point(io.mc.player.blockPosition());
        Comparator<Bin> nearest =
                Comparator.comparingInt(b -> b == io.active() ? -1 : b.at.distance(here));
        if (selected == null && !delivering) {
            if (stops.isEmpty()) {
                int free =
                        (int)
                                io.mc.player.getInventory().items.stream()
                                        .filter(ItemStack::isEmpty)
                                        .count();
                stops.addAll(DepotTrips.itinerary(routes.values(), here, free));
            }
            selected =
                    routes.keySet().stream()
                            .filter(
                                    b ->
                                            routes.get(b).stream()
                                                    .anyMatch(
                                                            m ->
                                                                    stops.contains(m.to())
                                                                            && space(m)))
                            .min(nearest)
                            .orElse(null);
            if (selected == null) {
                // Use compatible partial piles and any unused slots, even when the estimate was
                // conservative.
                var extra =
                        routes.values().stream()
                                .flatMap(List::stream)
                                .filter(this::space)
                                .min(
                                        Comparator.comparingInt(
                                                m ->
                                                        m.from() == io.active()
                                                                ? -1
                                                                : m.from().at.distance(here)))
                                .orElse(null);
                if (extra != null) {
                    stops.add(extra.to());
                    selected = extra.from();
                }
            }
            if (selected == null) {
                if (!freight.isEmpty()) beginDelivery();
                else if (!routes.isEmpty()) throw TaskFailure.pause("no_room");
                else {
                    // A source that was initially full may now have room for another class.
                    // Reuse the verified live contents instead of reopening all the shelves.
                    if (!overflowOnly && moved > 0 && passes < 4) {
                        plan();
                        if (!routes.isEmpty()) return false;
                    }
                    io.close();
                    io.book.save();
                    return true;
                }
            }
        }
        if (selected == null)
            selected =
                    freight.values().stream()
                            .map(t -> known(t.to()))
                            .distinct()
                            .min(nearest)
                            .orElseThrow(() -> TaskFailure.pause("depot_exchange"));
        var menu = io.open(selected);
        if (menu == null) return false;
        return delivering ? unload(menu) : load(menu);
    }
}

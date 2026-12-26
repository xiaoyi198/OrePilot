package com.example.orepilot.client;

import com.example.orepilot.client.DepotState.Bin;
import com.example.orepilot.client.DepotState.Stack;
import com.example.orepilot.client.TunnelPlanner.Point;
import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.*;
import java.util.function.Predicate;

/**
 * A deposit visits registered shelves only. All stock changes are acknowledged before accounting.
 */
final class Warehouse {
    private final DepotIO io;
    private final RunPlan plan;
    private final Predicate<ItemStack> cargo;
    private final Set<Point> refused = new HashSet<>();
    private DepotIO.Survey survey;
    private DepotBuild builder;
    private DepotSort sorter;
    private final Map<Stack, Integer> sending = new LinkedHashMap<>();
    private Bin selected;
    private Stack focus;
    private final String putId;
    private final int keep;
    private boolean compacted, expanded, staged, warned;
    private final boolean hadStrictTravel;
    Component detail = Component.empty();
    int moved;

    Warehouse(Minecraft mc, StationAccess station, RunPlan plan, Predicate<ItemStack> cargo) {
        this.plan = plan;
        var request = plan.request();
        if (request != null && request.action == DepotTask.Action.PUT) {
            putId = request.id;
            int count = RecipeCatalog.inventory(mc).getOrDefault(putId, 0);
            if (request.baseline < 0) {
                if (count < request.quantity)
                    throw TaskFailure.pause(
                            "depot_bag_short", SourceGuide.label(putId), request.quantity - count);
                request.baseline = count;
            }
            keep = request.baseline - request.quantity;
            if (station.log.trips == 0) station.log.trips++;
            this.cargo = s -> RecipeCatalog.basic(s) && RecipeCatalog.id(s).equals(putId);
        } else {
            putId = null;
            keep = 0;
            this.cargo = Objects.requireNonNull(cargo);
        }
        io = new DepotIO(mc, station, plan);
        hadStrictTravel = station.travel.strictTravel;
        if (io.depot.inTransit()) throw TaskFailure.pause("depot_resume_sort");
        if (putId == null) survey = new DepotIO.Survey(io, false, false);
    }

    int progress() {
        return builder == null ? 0 : builder.progress();
    }

    void release() {
        if (builder != null) builder.release();
        io.access.travel.strictTravel = hadStrictTravel;
    }

    private boolean mayBuild() {
        return putId == null
                && io.depot.layout != null
                && io.depot.automatic
                && OrePilotConfig.AUTO_PLACE_CHEST.get()
                && !expanded
                && !io.depot.availablePhases().isEmpty();
    }

    private void beginBuild() {
        io.close();
        io.book.save();
        io.access.travel.strictTravel = true;
        builder = new DepotBuild(io, plan, DepotLayout.Expansion.AUTO);
    }

    private boolean maintain() {
        if (builder != null) {
            if (!builder.tick()) {
                detail = builder.detail;
                return false;
            }
            builder = null;
            expanded = true;
            refused.clear();
            sorter = new DepotSort(io, true);
        }
        if (sorter != null) {
            detail = Component.translatable("activity.orepilot.depot_sort", sorter.moved);
            if (!sorter.tick()) return false;
            sorter = null;
            io.access.travel.strictTravel = hadStrictTravel;
        }
        if (survey != null) {
            detail = Component.translatable("activity.orepilot.depot_check");
            if (!survey.tick(io)) return false;
            survey = null;
            DepotBalance.classify(io.bins);
        }
        return true;
    }

    boolean tick() {
        if (!maintain()) return false;
        detail = Component.translatable("activity.orepilot.depositing");
        if (!sending.isEmpty()) {
            int delta = io.confirm();
            if (delta == 0) return false;
            if (delta != sending.values().stream().mapToInt(Integer::intValue).sum())
                throw TaskFailure.pause("depot_exchange");
            moved += delta;
            sending.forEach(
                    (key, n) -> {
                        io.access.log.stored(key.id(), n);
                        if (plan.order() != null && key.variant().isEmpty())
                            plan.order().deposit(key.id(), n);
                    });
            sending.clear();
            selected = null;
            io.book.save();
            refused.clear();
        }
        var inv = io.mc.player.getInventory();
        int limit =
                putId == null
                        ? Integer.MAX_VALUE
                        : RecipeCatalog.inventory(io.mc).getOrDefault(putId, 0) - keep;
        if (limit < 0) throw TaskFailure.pause("depot_exchange");
        ItemStack stack = ItemStack.EMPTY;
        Bin bin = selected;
        if (limit > 0) {
            if (bin != null) {
                stack =
                        inv.items.stream()
                                .filter(cargo)
                                .filter(s -> focus.same(DepotIO.key(s)))
                                .findFirst()
                                .orElse(ItemStack.EMPTY);
                if (stack.isEmpty()) throw TaskFailure.pause("depot_exchange");
            } else {
                var grouped = new LinkedHashMap<Stack, ItemStack>();
                for (var item : inv.items)
                    if (cargo.test(item)) {
                        var key = DepotIO.key(item).size(1);
                        grouped.putIfAbsent(key, item);
                    }
                if (!grouped.isEmpty()) {
                    var drop =
                            DepotIndex.drop(
                                    io.bins,
                                    grouped.keySet(),
                                    OreSurvey.point(io.mc.player.blockPosition()),
                                    refused,
                                    io.active());
                    focus = drop.key();
                    bin = drop.bin();
                    stack = grouped.get(focus);
                }
            }
        }
        long empty = inv.items.stream().filter(ItemStack::isEmpty).count();
        if (stack.isEmpty()) {
            if (staged && mayBuild()) {
                beginBuild();
                return false;
            }
            io.close();
            io.book.save();
            release();
            return true;
        }
        var key = DepotIO.key(stack);
        int used = DepotIndex.percent(io.bins);
        boolean merging = bin != null && bin.merge(key) > 0;
        boolean pressure = !merging && (bin == null || bin.buffer || putId == null && used >= 90);
        if (pressure && !compacted && !io.bins.isEmpty()) {
            io.close();
            compacted = true;
            refused.clear();
            survey = new DepotIO.Survey(io, true, true);
            return false;
        }
        if (!warned && used >= 80 && mayBuild()) {
            warned = true;
            ProfileActions.notifyPlayer(
                    Component.translatable("message.orepilot.depot_pressure", used));
        }
        if ((pressure || io.depot.pending != null) && mayBuild()) {
            if (empty >= 3 || bin == null) {
                beginBuild();
                return false;
            }
            staged = true;
        }
        if (bin == null)
            throw TaskFailure.pause(
                    io.bins.isEmpty()
                            ? "no_warehouse"
                            : io.depot.layout == null ? "depot_plan" : "full");
        selected = bin;
        var menu = io.open(bin);
        if (menu == null) return false;
        var into = io.findTarget(menu, stack, false);
        if (into == null
                || !DepotIndex.accepts(bin, key)
                || bin.buffer && !into.hasItem() && bin.free <= 4
                || merging && !into.hasItem()) {
            selected = null;
            refused.add(bin.at);
            io.close();
            return false;
        }
        int remaining = (int) Math.max(0, 3 - empty);
        int batch = 0;
        var here = bin.at;
        var decisions = new HashMap<Stack, Bin>();
        int[] floor =
                putId == null
                        ? null
                        : DepotReceipt.protect(
                                putId, keep, io.inventorySlots(putId), io.depot.lastGet);
        for (var from : menu.slots) {
            if (limit <= 0 || !io.room() || staged && !expanded && batch >= Math.max(1, remaining))
                break;
            if (from.container != inv
                    || !from.hasItem()
                    || !from.mayPickup(io.mc.player)
                    || !cargo.test(from.getItem())) continue;
            var item = from.getItem();
            int available = item.getCount() - (floor == null ? 0 : floor[from.getContainerSlot()]);
            if (available <= 0) continue;
            var k = DepotIO.key(item);
            if (!k.same(key)) {
                var target =
                        decisions.computeIfAbsent(
                                k.size(1),
                                ignored ->
                                        DepotIndex.target(io.bins, k, here, Set.of()).orElse(null));
                if (target != bin) continue;
            }
            var slot = io.findTarget(menu, item, false);
            if (slot == null) continue;
            if (bin.buffer
                    && !slot.hasItem()
                    && menu.slots.stream().filter(io::chest).filter(q -> !q.hasItem()).count() <= 4)
                break;
            if (batch == 0 || !key.same(k)) {
                int incoming =
                        inv.items.stream()
                                .filter(q -> ItemStack.isSameItemSameTags(q, item))
                                .mapToInt(ItemStack::getCount)
                                .sum();
                DepotIndex.assign(bin, k.size(incoming), io.bins);
            }
            int n = io.send(menu, from, slot, Math.min(limit, available), !bin.buffer);
            limit -= n;
            sending.merge(k.size(1), n, Integer::sum);
            batch++;
        }
        if (!io.moving()) throw TaskFailure.pause("depot_exchange");
        return false;
    }
}

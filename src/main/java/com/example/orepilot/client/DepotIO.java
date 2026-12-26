package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.pos;

import com.example.orepilot.client.DepotState.Bin;
import com.example.orepilot.client.DepotState.Stack;

import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/** Only reads opened menus. No block-entity inventory reads or fabricated stacks. */
final class DepotIO {
    final Minecraft mc;
    final StationAccess access;
    final DepotBook book;
    final List<Bin> bins;
    final DepotState depot;
    // Per operation only. The disk index suggests candidates, never authorizes a withdrawal.
    final Set<Bin> observed = new LinkedHashSet<>();
    private Bin active;
    private final boolean trackOrder;
    private final Set<Bin> disordered = new LinkedHashSet<>();
    private Bin arranging;
    private int settle;
    private MenuBatch batch;
    private AbstractContainerMenu batchMenu, lastMenu;

    DepotIO(Minecraft mc, StationAccess access, RunPlan plan) {
        this.mc = mc;
        this.access = access;
        trackOrder = plan.request() != null && plan.request().action == DepotTask.Action.SORT;
        book = DepotBook.bind(plan.profile());
        depot = book.depot();
        bins = book.bins(plan.supply());
    }

    static Stack key(ItemStack stack) {
        String id = RecipeCatalog.id(stack);
        String variant =
                RecipeCatalog.basic(stack) ? "" : WorldFiles.id(String.valueOf(stack.getTag()));
        return new Stack(
                id,
                variant,
                stack.getCount(),
                stack.getMaxStackSize(),
                DepotGroups.family(id, group(stack, id)));
    }

    private static final Set<String> FORGE_GROUPS =
            Set.of(
                    "ores",
                    "raw_materials",
                    "ingots",
                    "gems",
                    "dusts",
                    "nuggets",
                    "cobblestone",
                    "stone",
                    "sand",
                    "sandstone",
                    "gravel",
                    "crops",
                    "seeds",
                    "tools",
                    "armors",
                    "storage_blocks",
                    "plates",
                    "rods",
                    "gears",
                    "wires",
                    "dyes",
                    "glass",
                    "glass_panes",
                    "mushrooms",
                    "fruits",
                    "vegetables",
                    "fish",
                    "leather",
                    "rubber");
    private static final Set<String> REDSTONE =
            Set.of(
                    "redstone",
                    "redstone_torch",
                    "redstone_block",
                    "repeater",
                    "comparator",
                    "lever",
                    "observer",
                    "dropper",
                    "dispenser",
                    "piston",
                    "sticky_piston",
                    "tripwire_hook",
                    "hopper",
                    "daylight_detector",
                    "target");
    private static final Set<String> MOB_DROPS =
            Set.of(
                    "bone",
                    "rotten_flesh",
                    "gunpowder",
                    "string",
                    "spider_eye",
                    "feather",
                    "leather",
                    "slime_ball",
                    "blaze_rod",
                    "ghast_tear",
                    "ender_pearl",
                    "magma_cream",
                    "phantom_membrane",
                    "ink_sac",
                    "glow_ink_sac");

    private static String group(ItemStack stack, String id) {
        String path = id.substring(id.indexOf(':') + 1);
        if (stack.is(net.minecraft.tags.ItemTags.LOGS)
                || stack.is(net.minecraft.tags.ItemTags.PLANKS)
                || stack.is(net.minecraft.tags.ItemTags.SAPLINGS)) return "wood";
        if (id.startsWith("minecraft:")) {
            if (REDSTONE.contains(path)) return "redstone";
            if (MOB_DROPS.contains(path)) return "drops";
        }
        String tag =
                stack.getTags()
                        .map(t -> t.location())
                        .filter(t -> t.getNamespace().equals("forge"))
                        .map(t -> t.getPath().split("/", 2)[0])
                        .filter(FORGE_GROUPS::contains)
                        .sorted()
                        .map(t -> "#forge:" + t)
                        .findFirst()
                        .orElse(null);
        if (tag != null) return tag;
        if (!id.startsWith("minecraft:")) return "@" + id.split(":")[0];
        if (stack.isEdible()) return "food";
        if (stack.isDamageableItem()) return "equipment";
        if (stack.getItem() instanceof BlockItem) return "blocks";
        return "other";
    }

    AbstractContainerMenu open(Bin bin) {
        if (batch != null || access.travel.clock < settle) return null;
        if (active != null && active != bin) {
            close();
            return null;
        }
        book.verify(bin);
        active = bin;
        var at = pos(bin.at);
        if (!mc.level.hasChunkAt(at)) {
            access.travel.walk(mc.player, at, 3);
            return null;
        }
        if (!access.occupied()
                && depot.layout != null
                && !bin.code.startsWith("S-")
                && Hands.hit(mc.player, at, false) == null) {
            var state = mc.level.getBlockState(at);
            if (state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock) {
                var face = state.getValue(net.minecraft.world.level.block.ChestBlock.FACING);
                var approach = at.relative(face).atY(depot.layout.entrance().y() + 1);
                if (!access.travel.walk(mc.player, approach, 0)) return null;
            }
        }
        var menu = access.open(at, false);
        if (menu == null) return null;
        if (menu != lastMenu) {
            lastMenu = menu;
            access.log.opened++;
        }
        update(bin, menu);
        return menu;
    }

    void close() {
        if (batch != null) throw TaskFailure.pause("depot_exchange");
        access.close();
        active = null;
        settle = access.travel.clock + 4;
    }

    boolean chest(Slot s) {
        return s.container != mc.player.getInventory() && s.isActive();
    }

    void update(Bin bin, AbstractContainerMenu menu) {
        if (mc.player.containerMenu != menu || !menu.getCarried().isEmpty())
            throw TaskFailure.pause("menu_changed");
        var stacks = new ArrayList<Stack>();
        int slots = 0, free = 0;
        for (var slot : menu.slots) {
            if (!chest(slot)) continue;
            slots++;
            if (!slot.hasItem()) {
                free++;
                continue;
            }
            if (slot.mayPickup(mc.player)) {
                var key = key(slot.getItem());
                stacks.add(
                        new Stack(
                                key.id(),
                                key.variant(),
                                key.count(),
                                Math.min(key.max(), slot.getMaxStackSize(slot.getItem())),
                                key.group()));
            }
        }
        if (slots == 0 || bin.mate != null && slots != 54)
            throw TaskFailure.pause("depot_changed", pos(bin.at).toShortString());
        bin.stacks = stacks;
        bin.slots = slots;
        bin.free = free;
        bin.checked = System.currentTimeMillis();
        observed.add(bin);
        if (trackOrder && !bin.buffer) {
            // A generic modded menu might assign special meanings to positions.
            if (menu.getClass() == ChestMenu.class
                    && slots == stacks.size() + free
                    && !layout(menu).isEmpty()) disordered.add(bin);
            else disordered.remove(bin);
        }
    }

    private List<DepotOrder.Switch> layout(AbstractContainerMenu menu) {
        var state = new ArrayList<Stack>();
        for (var slot : menu.slots) {
            if (!chest(slot)) continue;
            state.add(slot.hasItem() ? key(slot.getItem()) : null);
        }
        return DepotOrder.arrange(state);
    }

    int disordered() {
        return disordered.size();
    }

    /** Only revisit shelves whose last verified snapshot contains gaps or interleaved items. */
    boolean arrange() {
        if (moving() && confirm() == 0) return false;
        if (arranging != null && !disordered.contains(arranging)) {
            close();
            arranging = null;
        }
        if (disordered.isEmpty()) {
            close();
            book.save();
            return true;
        }
        if (arranging == null) {
            var here = OreSurvey.point(mc.player.blockPosition());
            arranging =
                    disordered.stream()
                            .min(Comparator.comparingInt(b -> b.at.distance(here)))
                            .orElseThrow();
        }
        var menu = open(arranging);
        if (menu == null || !disordered.contains(arranging)) return false;
        if (compact(menu)) return false;
        var slots = menu.slots.stream().filter(this::chest).toList();
        for (var change : layout(menu)) {
            if (!room()) break;
            if (batch == null) {
                batch = new MenuBatch(mc, menu, access.travel.clock);
                batchMenu = menu;
            }
            batch.arrange(slots.get(change.source()), slots.get(change.target()));
        }
        if (!moving()) throw TaskFailure.pause("depot_exchange");
        return false;
    }

    Slot findTarget(AbstractContainerMenu menu, ItemStack item, boolean player) {
        for (boolean occupied : new boolean[] {true, false})
            for (var slot : menu.slots) {
                if (!slot.isActive()
                        || (slot.container == mc.player.getInventory()) != player
                        || slot.hasItem() != occupied
                        || !slot.mayPlace(item)) continue;
                if (!occupied
                        || ItemStack.isSameItemSameTags(slot.getItem(), item)
                                && slot.getItem().getCount() < slot.getMaxStackSize(item))
                    return slot;
            }
        return null;
    }

    int[] inventorySlots(String id) {
        var items = mc.player.getInventory().items;
        int[] counts = new int[items.size()];
        for (int i = 0; i < items.size(); i++) {
            var item = items.get(i);
            if (RecipeCatalog.basic(item) && id.equals(RecipeCatalog.id(item)))
                counts[i] = item.getCount();
        }
        return counts;
    }

    Slot packTarget(AbstractContainerMenu menu, ItemStack item, int amount) {
        Slot free = null;
        var inv = mc.player.getInventory();
        for (var s : menu.slots) {
            if (s.container != inv
                    || s.getContainerSlot() >= 36
                    || !s.isActive()
                    || !s.mayPlace(item)) continue;
            if (!s.hasItem()) {
                if (s.getContainerSlot() >= 9 && free == null) free = s;
            } else if (ItemStack.isSameItemSameTags(s.getItem(), item)
                    && s.getItem().getCount() + amount <= s.getMaxStackSize(item)) return s;
        }
        return free != null ? free : findTarget(menu, item, true);
    }

    boolean room() {
        return batch == null || batch.room();
    }

    Bin active() {
        return active;
    }

    int start(AbstractContainerMenu menu, Slot from, Slot to, int limit) {
        return send(menu, from, to, limit, false);
    }

    int send(AbstractContainerMenu menu, Slot from, Slot to, int limit, boolean quick) {
        if (active == null
                || from == null
                || to == null
                || from == to
                || !from.hasItem()
                || limit < 1
                || !room()) throw TaskFailure.pause("depot_exchange");
        if (batch == null) {
            batch = new MenuBatch(mc, menu, access.travel.clock);
            batchMenu = menu;
        }
        if (menu != batchMenu) throw TaskFailure.pause("depot_exchange");
        int n = quick ? batch.quick(from, limit) : 0;
        if (n == 0) n = batch.move(from, to, limit);
        if (n <= 0) throw TaskFailure.pause("depot_exchange");
        return n;
    }

    boolean moving() {
        return batch != null;
    }

    int confirm() {
        if (batch == null) return 0;
        try {
            if (!batch.verified(access.travel.clock)) return 0;
            int n = batch.total();
            update(active, batchMenu);
            access.log.batches++;
            com.example.orepilot.OrePilot.LOGGER.debug(
                    "Verified storage batch {} x{}", active.code, n);
            batch = null;
            batchMenu = null;
            return n;
        } catch (TaskFailure e) {
            active.checked = 0;
            book.save();
            throw e;
        }
    }

    boolean compact(AbstractContainerMenu menu) {
        for (var into : menu.slots) {
            if (!chest(into)
                    || !into.hasItem()
                    || !into.mayPlace(into.getItem())
                    || into.getItem().getCount() >= into.getMaxStackSize(into.getItem())) continue;
            for (var from : menu.slots) {
                if (from.index <= into.index
                        || !chest(from)
                        || !from.hasItem()
                        || !from.mayPickup(mc.player)
                        || !ItemStack.isSameItemSameTags(from.getItem(), into.getItem())) continue;
                start(menu, from, into, from.getItem().getCount());
                if (!room()) return true;
                if (into.getItem().getCount() >= into.getMaxStackSize(into.getItem())) break;
            }
        }
        return moving();
    }

    Map<String, Integer> stock() {
        Map<String, Integer> result = new LinkedHashMap<>();
        for (var bin : bins)
            for (var item : bin.stacks)
                if (item.variant().isEmpty()) result.merge(item.id(), item.count(), Integer::sum);
        return result;
    }

    static final class Survey {
        private final Deque<Bin> todo;
        private final boolean compact;
        private final String id;
        private final boolean plain;
        private int needed;

        Survey(DepotIO io, boolean force, boolean compact) {
            this.compact = compact;
            this.id = null;
            this.plain = false;
            todo = new ArrayDeque<>();
            long now = System.currentTimeMillis();
            for (var bin : io.bins)
                if (compact || !io.observed.contains(bin) && (force || !bin.fresh(now)))
                    todo.add(bin);
        }

        Survey(DepotIO io, String id, boolean plain, int need) {
            this.compact = false;
            this.id = id;
            this.plain = plain;
            this.needed = need;
            todo =
                    new ArrayDeque<>(
                            DepotIndex.candidates(
                                    io.bins,
                                    id,
                                    plain,
                                    OreSurvey.point(io.mc.player.blockPosition())));
        }

        void first(Bin bin) {
            if (bin != null && todo.remove(bin)) todo.addFirst(bin);
        }

        int remaining() {
            return todo.size();
        }

        boolean tick(DepotIO io) {
            if (io.moving() && io.confirm() == 0) return false;
            if (todo.isEmpty()) return true;
            var bin = todo.element();
            var menu = io.open(bin);
            if (menu == null) return false;
            if (compact && io.compact(menu)) return false;
            if (id != null) {
                needed -= plain ? bin.plain(id) : bin.quantity(id);
                if (needed <= 0) {
                    todo.clear();
                    io.book.save();
                    if (!plain) io.close();
                    return true;
                }
            }
            io.close();
            todo.remove();
            if (todo.isEmpty()) io.book.save();
            return todo.isEmpty();
        }
    }
}

package com.example.orepilot.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

final class StationAccess {
    private final Minecraft mc;
    final Travel travel;
    final RunLog log;
    private AbstractContainerMenu owned;
    private BlockPos opening;
    private int requested, aimed;

    private enum Station {
        CRAFT,
        STORAGE,
        FURNACE
    }

    private Station requestedKind;
    private BlockPos location;
    IronBatch pending;

    StationAccess(Minecraft mc, Travel travel, RunLog log) {
        this.log = log;
        this.mc = mc;
        this.travel = travel;
    }

    boolean occupied() {
        return owned != null || opening != null;
    }

    boolean foreignMenu() {
        var menu = mc.player.containerMenu;
        return menu != mc.player.inventoryMenu && menu != owned && opening == null;
    }

    AbstractContainerMenu open(BlockPos at, boolean table) {
        return open(at, table ? Station.CRAFT : Station.STORAGE);
    }

    AbstractFurnaceMenu furnace(BlockPos at) {
        return (AbstractFurnaceMenu) open(at, Station.FURNACE);
    }

    private AbstractContainerMenu open(BlockPos at, Station kind) {
        DepotBook.checkAccess(at);
        if (occupied() && (!at.equals(location) || requestedKind != kind))
            throw TaskFailure.pause("menu_changed");
        var p = mc.player;
        var menu = p.containerMenu;
        if (owned != null) {
            if (menu != owned || !owned.getCarried().isEmpty())
                throw TaskFailure.pause("menu_changed");
            return owned;
        }
        if (opening != null) {
            if (menu != p.inventoryMenu) {
                if ((kind == Station.CRAFT) != (menu instanceof CraftingMenu)
                        || (kind == Station.FURNACE) != (menu instanceof AbstractFurnaceMenu)
                        || !menu.getCarried().isEmpty()
                        || kind == Station.STORAGE
                                && (menu.slots.stream().anyMatch(slot -> slot instanceof ResultSlot)
                                        || menu.slots.stream()
                                                .noneMatch(
                                                        slot ->
                                                                slot.container
                                                                        == p.getInventory())))
                    throw TaskFailure.pause("menu_changed");
                if (travel.clock - requested < 6) return null;
                opening = null;
                owned = menu;
                return menu;
            }
            if (travel.clock - requested > 80)
                throw TaskFailure.pause("cannot_open", at.toShortString());
            return null;
        }
        if (menu != p.inventoryMenu || !menu.getCarried().isEmpty())
            throw TaskFailure.pause("menu_changed");
        if (Hands.hit(p, at, false) == null && !travel.reach(p, at, 2, false)) return null;
        travel.stop();
        boolean valid =
                switch (kind) {
                    case CRAFT ->
                            mc.level
                                    .getBlockState(at)
                                    .is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE);
                    case FURNACE -> IronBatch.supported(mc.level.getBlockState(at));
                    case STORAGE -> StorageManager.isStorageBlock(mc.level, at);
                };
        if (!valid) throw TaskFailure.pause("cannot_open", at.toShortString());
        var hit = Hands.hit(p, at, false);
        if (hit == null) throw TaskFailure.pause("cannot_open", at.toShortString());
        if (aimed++ == 0) {
            Hands.aim(p, hit.getLocation());
            return null;
        }
        opening = at;
        requestedKind = kind;
        location = at.immutable();
        requested = travel.clock;
        Hands.interact(mc, hit);
        return null;
    }

    boolean place(BlockPos at, Item item, Block block) {
        var p = mc.player;
        if (mc.level.getBlockState(at).is(block)) {
            aimed = 0;
            return true;
        }
        if (aimed > 1) {
            if (travel.clock - requested > 60) throw TaskFailure.pause("place_failed");
            return false;
        }
        if (!travel.reach(p, at, 2, false)) return false;
        if (p.containerMenu != p.inventoryMenu
                || !mc.level.getBlockState(at).isAir()
                || at.equals(p.blockPosition())
                || at.equals(p.blockPosition().above())) throw TaskFailure.pause("place_failed");
        var slot =
                item == Items.CHEST
                        ? InventoryManager.findHotbarChest(p)
                        : InventoryManager.findHotbarCraftingTable(p);
        if (slot.isEmpty()) {
            if (!InventoryManager.moveMatchingToHotbar(mc, p, s -> s.is(item)))
                throw TaskFailure.pause("place_failed");
            return false;
        }
        p.getInventory().selected = slot.getAsInt();
        var hit = Hands.hit(p, at.below(), true);
        if (hit == null) throw TaskFailure.pause("place_failed");
        if (aimed++ == 0) Hands.aim(p, hit.getLocation());
        else {
            requested = travel.clock;
            Hands.interact(mc, hit);
        }
        return false;
    }

    void close() {
        if (owned != null
                && mc.player != null
                && mc.player.containerMenu == owned
                && owned.getCarried().isEmpty()) mc.player.closeContainer();
        owned = null;
        opening = null;
        aimed = 0;
    }
}

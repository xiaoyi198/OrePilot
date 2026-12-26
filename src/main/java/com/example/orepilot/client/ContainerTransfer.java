package com.example.orepilot.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A move ends with an empty cursor. Exact quantities use whole stacks or a short sequence of legal
 * splits.
 */
final class ContainerTransfer {
    static int transferSize(int stack, int space, int remaining) {
        if (stack < 1 || space < 1 || remaining < 1) return 0;
        return Math.min(remaining, Math.min(stack, space));
    }

    static int transfer(Minecraft mc, AbstractContainerMenu menu, Slot from, int limit) {
        var inventory = mc.player.getInventory();
        if (mc.player.containerMenu != menu || !menu.getCarried().isEmpty())
            throw TaskFailure.pause("menu_changed");
        if (!from.isActive() || !from.mayPickup(mc.player)) return 0;
        var item = from.getItem();
        if (item.isEmpty()) return 0;
        boolean sourcePlayer = from.container == inventory;
        // Top up compatible stacks before taking another slot.
        for (boolean merge : new boolean[] {true, false})
            for (Slot into : menu.slots) {
                if ((into.container == inventory) == sourcePlayer
                        || !into.isActive()
                        || !into.mayPlace(item)
                        || into.hasItem() != merge
                        || merge && !ItemStack.isSameItemSameTags(into.getItem(), item)) continue;
                int move = transferTo(mc, menu, from, into, limit);
                if (move > 0) return move;
            }
        return 0;
    }

    static int transferTo(
            Minecraft mc, AbstractContainerMenu menu, Slot from, Slot into, int limit) {
        if (mc.player.containerMenu != menu || !menu.getCarried().isEmpty())
            throw TaskFailure.pause("menu_changed");
        var item = from.getItem();
        if (item.isEmpty()
                || !from.mayPickup(mc.player)
                || !into.mayPlace(item)
                || !from.isActive()
                || !into.isActive()
                || into.hasItem() && !ItemStack.isSameItemSameTags(item, into.getItem())) return 0;
        int capacity = into.getMaxStackSize(item) - into.getItem().getCount();
        int move = transferSize(item.getCount(), capacity, limit);
        if (move == 0) return 0;
        boolean reverse =
                from.mayPlace(item)
                        && into.mayPickup(mc.player)
                        && !(menu instanceof net.minecraft.world.inventory.AbstractFurnaceMenu);
        if (!from.mayPlace(item) && move < item.getCount()) return 0;
        if ((!reverse || item.getMaxStackSize() > 64) && move < Math.min(item.getCount(), capacity))
            move = Math.min(move, 4);
        int[] path =
                SplitClicks.plan(
                        item.getCount(),
                        into.getItem().getCount(),
                        from.getMaxStackSize(item),
                        into.getMaxStackSize(item),
                        move,
                        reverse);
        for (int step : path) click(mc, menu, step < 2 ? from : into, step & 1);
        if (!menu.getCarried().isEmpty()) throw TaskFailure.pause("menu_changed");
        return move;
    }

    private static void click(Minecraft mc, AbstractContainerMenu menu, Slot slot, int button) {
        mc.gameMode.handleInventoryMouseClick(
                menu.containerId, slot.index, button, ClickType.PICKUP, mc.player);
    }

    private ContainerTransfer() {}
}

package com.example.orepilot.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/** One window, a short burst of ordinary inventory clicks, and a receipt covering all slots. */
final class MenuBatch {
    private final Minecraft mc;
    private final AbstractContainerMenu menu;
    private final ItemStack[] expected;
    private final int sent, limit;
    private int operations, total;

    MenuBatch(Minecraft mc, AbstractContainerMenu menu, int clock) {
        this.mc = mc;
        this.menu = menu;
        this.sent = clock;
        limit = ServerConsent.multiplayer(mc) ? 5 : 12;
        valid();
        expected = new ItemStack[menu.slots.size()];
        for (var s : menu.slots) expected[s.index] = s.getItem().copy();
    }

    private void valid() {
        if (mc.player.containerMenu != menu || !menu.getCarried().isEmpty())
            throw TaskFailure.pause("depot_exchange");
    }

    private void check(Slot slot) {
        var a = slot.getItem();
        var b = expected[slot.index];
        if (!(a.isEmpty() && b.isEmpty())
                && (a.getCount() != b.getCount() || !ItemStack.isSameItemSameTags(a, b)))
            throw TaskFailure.pause("depot_exchange");
    }

    private void expect(Slot slot, ItemStack identity, int count) {
        expected[slot.index] = count == 0 ? ItemStack.EMPTY : identity.copyWithCount(count);
        check(slot);
    }

    boolean room() {
        return operations < limit;
    }

    int total() {
        return total;
    }

    int move(Slot from, Slot into, int max) {
        if (!room()) return 0;
        valid();
        check(from);
        check(into);
        var original = from.getItem().copy();
        int before = into.getItem().getCount();
        int n = ContainerTransfer.transferTo(mc, menu, from, into, max);
        if (n <= 0) return 0;
        valid();
        expect(from, original, original.getCount() - n);
        expect(into, original, before + n);
        operations += n == original.getCount() ? 2 : 4;
        total += n;
        return n;
    }

    /** Reorder only ordinary chest slots. A transaction always finishes with an empty cursor. */
    void arrange(Slot from, Slot to) {
        if (!room()
                || from == to
                || menu.getClass() != ChestMenu.class
                || !from.hasItem()
                || from.container == mc.player.getInventory()
                || to.container == mc.player.getInventory()
                || !from.isActive()
                || !to.isActive()
                || !from.mayPickup(mc.player)
                || !to.mayPlace(from.getItem())
                || to.getMaxStackSize(from.getItem()) < from.getItem().getCount())
            throw TaskFailure.pause("depot_exchange");
        valid();
        check(from);
        check(to);
        var a = from.getItem().copy();
        var b = to.getItem().copy();
        if (b.isEmpty()) {
            if (move(from, to, a.getCount()) != a.getCount())
                throw TaskFailure.pause("depot_exchange");
            return;
        }
        if (!to.mayPickup(mc.player) || !from.mayPlace(b) || from.getMaxStackSize(b) < b.getCount())
            throw TaskFailure.pause("depot_exchange");
        if (ItemStack.isSameItemSameTags(a, b)) {
            int delta = a.getCount() - b.getCount();
            int moved = delta > 0 ? move(from, to, delta) : move(to, from, -delta);
            if (moved <= 0 || moved != Math.abs(delta)) throw TaskFailure.pause("depot_exchange");
            return;
        }
        for (var slot : List.of(from, to, from))
            mc.gameMode.handleInventoryMouseClick(
                    menu.containerId, slot.index, 0, ClickType.PICKUP, mc.player);
        operations += 3;
        valid();
        expect(from, b, b.getCount());
        expect(to, a, a.getCount());
        total += a.getCount() + b.getCount();
    }

    /** Shift-click only when the ordinary chest menu can choose any compatible destination slot. */
    int quick(Slot source, int max) {
        if (!room()
                || menu.getClass() != ChestMenu.class
                || !source.isActive()
                || !source.mayPickup(mc.player)
                || !source.hasItem()
                || source.getItem().getCount() > max) return 0;
        valid();
        check(source);
        var identity = source.getItem().copy();
        int before = identity.getCount();
        boolean player = source.container == mc.player.getInventory();
        InventoryManager.quickMove(mc, mc.player, menu, source.index);
        operations++;
        valid();
        int left = source.getItem().getCount();
        if (left < 0 || left > before) throw TaskFailure.pause("depot_exchange");
        expect(source, identity, left);
        int received = 0;
        for (var slot : menu.slots) {
            if (slot == source) continue;
            var old = expected[slot.index];
            int n = slot.getItem().getCount() - old.getCount();
            if (n == 0) {
                check(slot);
                continue;
            }
            if ((slot.container == mc.player.getInventory()) == player
                    || n < 0
                    || !old.isEmpty() && !ItemStack.isSameItemSameTags(old, identity))
                throw TaskFailure.pause("depot_exchange");
            expect(slot, identity, old.getCount() + n);
            received += n;
        }
        if (received != before - left) throw TaskFailure.pause("depot_exchange");
        total += received;
        return received;
    }

    boolean verified(int clock) {
        if (clock - sent < (ServerConsent.multiplayer(mc) ? 7 : 4)) return false;
        valid();
        if (menu.slots.size() != expected.length) throw TaskFailure.pause("depot_exchange");
        for (var s : menu.slots) check(s);
        return true;
    }
}

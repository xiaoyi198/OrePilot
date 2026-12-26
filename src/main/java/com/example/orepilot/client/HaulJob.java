package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.pos;

import net.minecraft.client.Minecraft;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.*;

/**
 * Bounded, acknowledged transfers between two named containers. Never shift-click the player's
 * pre-existing stock.
 */
final class HaulJob {
    private final FieldTask job;
    private final Minecraft mc;
    private final StationAccess station;
    private int due;
    private int refused;
    private MenuBatch batch;

    HaulJob(FieldTask job, Minecraft mc, StationAccess station) {
        this.job = job;
        this.mc = mc;
        this.station = station;
        if (job.initial < 0) job.initial = count();
    }

    private boolean wanted(ItemStack stack) {
        return RecipeCatalog.basic(stack) && RecipeCatalog.id(stack).equals(job.spec.item());
    }

    private int count() {
        return mc.player.getInventory().items.stream()
                .filter(this::wanted)
                .mapToInt(ItemStack::getCount)
                .sum();
    }

    boolean tick() {
        if (station.travel.clock < due) return false;
        if (batch != null) {
            if (!batch.verified(station.travel.clock)) return false;
            batch = null;
        }
        int now = count();
        if (job.waitingCount >= 0) {
            int delta = job.delivering ? job.waitingCount - now : now - job.waitingCount;
            if (delta < 0 || delta > job.transported) throw TaskFailure.pause("menu_changed");
            if (delta == 0 && ++refused >= 3) throw TaskFailure.pause("supply_rejected");
            if (delta > 0) {
                refused = 0;
                if (job.delivering) {
                    job.progress += delta;
                    station.log.stored(job.spec.item(), delta);
                }
            }
            job.waitingCount = -1;
        }
        int cargo = now - job.initial;
        if (cargo < 0 || job.progress + cargo > job.limit())
            throw TaskFailure.pause("menu_changed");
        if (job.progress == job.limit()) {
            station.close();
            return true;
        }
        if (job.delivering && cargo == 0) return switchSide(false);
        if (!job.delivering && job.progress + cargo == job.limit()) return switchSide(true);
        var src = pos(job.spec.source());
        var dst = pos(job.spec.destination());
        if (StorageManager.canonical(mc.level, src).equals(StorageManager.canonical(mc.level, dst)))
            throw TaskFailure.pause("same_chest");
        AbstractContainerMenu menu = station.open(job.delivering ? dst : src, false);
        if (menu == null) return false;
        var inventory = mc.player.getInventory();
        int limit = job.delivering ? cargo : job.limit() - job.progress - cargo;
        var wave = new MenuBatch(mc, menu, station.travel.clock);
        for (Slot from : menu.slots) {
            if (!wave.room() || wave.total() >= limit) break;
            if ((from.container == inventory) != job.delivering
                    || !from.isActive()
                    || !from.mayPickup(mc.player)
                    || !wanted(from.getItem())) continue;
            if (wave.quick(from, limit - wave.total()) > 0) continue;
            for (boolean occupied : new boolean[] {true, false})
                for (Slot to : menu.slots) {
                    if (!wave.room() || wave.total() >= limit || !from.hasItem()) break;
                    if ((to.container == inventory) == job.delivering
                            || !to.isActive()
                            || to.hasItem() != occupied
                            || !to.mayPlace(from.getItem())
                            || occupied
                                    && !ItemStack.isSameItemSameTags(to.getItem(), from.getItem()))
                        continue;
                    wave.move(from, to, limit - wave.total());
                }
        }
        if (wave.total() > 0) {
            batch = wave;
            job.waitingCount = now;
            job.transported = wave.total();
            due = station.travel.clock + 4;
            return false;
        }
        if (!job.delivering && cargo > 0) return switchSide(true);
        throw TaskFailure.pause(
                job.delivering ? "haul_full" : "haul_empty", job.progress, job.limit());
    }

    private boolean switchSide(boolean deliver) {
        station.close();
        job.delivering = deliver;
        due = station.travel.clock + 5;
        return false;
    }
}

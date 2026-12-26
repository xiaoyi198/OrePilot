package com.example.orepilot.client;

import com.example.orepilot.config.MiningProfile;
import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Locale;
import java.util.function.BooleanSupplier;

final class FieldRunner {
    private final FieldTask job;
    private final FieldActions actions;
    private final BooleanSupplier work;

    FieldRunner(Minecraft mc, Travel travel, StationAccess station, RunPlan plan) {
        job = plan.field();
        actions =
                new FieldActions(
                        mc, travel, plan.home(), Targets.expand(plan.profile().oreBlacklist));
        work =
                switch (job.spec.kind()) {
                    case TIMBER, FARM -> new Grove(actions, job)::tick;
                    case ROAD, TUNNEL, FILL -> new Construction(actions, job)::tick;
                    case BREED -> new Husbandry(actions, job)::tick;
                    case HAUL -> new HaulJob(job, mc, station)::tick;
                };
    }

    static Component label(FieldSpec.Kind kind) {
        return Component.translatable("field.orepilot." + kind.name().toLowerCase(Locale.ROOT));
    }

    boolean tick() {
        if (!actions.ready()) return false;
        return work.getAsBoolean();
    }

    void interrupt() {
        actions.reset();
    }

    void release() {
        actions.release();
    }

    Component detail() {
        return Component.translatable(
                "activity.orepilot.field",
                label(job.spec.kind()),
                job.progress,
                job.limit(),
                job.changed,
                job.skipped.size());
    }

    static boolean cargo(
            FieldTask field, ItemStack item, MiningProfile profile, boolean finishing) {
        if (field.hauling()) return false;
        String id = RecipeCatalog.id(item);
        if (id.equals(field.spec.item())
                || !finishing && id.equals(field.sapling)
                || profile.customSupplyItems.contains(id)
                || OrePilotConfig.PROTECTED_ITEMS.get().contains(id)
                || !RecipeCatalog.basic(item)
                || item.isDamageableItem()
                || item.getMaxStackSize() == 1) return false;
        if (field.spec.kind() == FieldSpec.Kind.TIMBER) {
            if (item.is(ItemTags.SAPLINGS)) return finishing;
            if (item.is(ItemTags.LOGS)) return true;
        }
        if (field.spec.kind() == FieldSpec.Kind.FARM) {
            if (item.is(Items.WHEAT_SEEDS)
                    || item.is(Items.BEETROOT_SEEDS)
                    || item.is(Items.NETHER_WART)
                    || item.is(Items.CARROT)
                    || item.is(Items.POTATO)) return finishing;
        }
        if (field.spec.kind() == FieldSpec.Kind.BREED) return false;
        return !InventoryManager.isProtected(item);
    }
}

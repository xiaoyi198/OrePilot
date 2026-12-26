package com.example.orepilot.client;

import com.example.orepilot.config.MiningProfile;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;

import java.util.Set;

record RunPlan(
        MiningProfile profile,
        BlockPos home,
        BlockPos warehouse,
        BlockPos supply,
        BlockPos table,
        Set<Block> targets,
        Mode mode,
        MaterialOrder order,
        FieldTask field,
        int minutes,
        long waitUntil,
        DepotTask.Request request) {
    enum Mode {
        MINE,
        DEPOSIT,
        HOME,
        STOCK,
        ORDER,
        AUDIT,
        FIELD,
        DEPOT,
        WAIT
    }

    RunPlan timing(int budget, long due) {
        return new RunPlan(
                profile, home, warehouse, supply, table, targets, mode, order, field, budget, due,
                request);
    }

    boolean gathering() {
        return mode == Mode.MINE || mode == Mode.ORDER || mode == Mode.FIELD;
    }

    static RunPlan from(
            Minecraft mc,
            MiningProfile profile,
            Mode mode,
            MaterialOrder order,
            FieldTask field,
            DepotTask.Request request) {
        var home = location(mc, profile.homePosition);
        if (home == null) throw TaskFailure.pause("home");
        var book = DepotBook.bind(profile);
        if (book.otherShipment() && mode != Mode.HOME)
            throw TaskFailure.pause("depot_other_shipment");
        if (book.depot().inTransit()
                && mode != Mode.HOME
                && mode != Mode.AUDIT
                && !(mode == Mode.DEPOT
                        && request != null
                        && (request.action == DepotTask.Action.SORT
                                || request.action == DepotTask.Action.SCAN)))
            throw TaskFailure.pause("depot_resume_sort");
        var chest = profile.registeredChest ? location(mc, profile.chestPosition) : null;
        var stock = location(mc, profile.supplyPosition);
        var table = location(mc, profile.craftingPosition);
        if (chest != null
                && book.bins(stock).stream()
                        .noneMatch(
                                b ->
                                        b.includes(
                                                OreSurvey.point(
                                                        RunPlan.location(
                                                                mc, profile.chestPosition))))) {
            if (mode == Mode.FIELD && field != null && field.hauling())
                throw TaskFailure.pause("depot_locked");
            chest = null;
        }
        if ((mode == Mode.DEPOSIT || mode == Mode.AUDIT) && chest == null) chest = home;
        if (stock != null
                && chest != null
                && StorageManager.canonical(mc.level, stock)
                        .equals(StorageManager.canonical(mc.level, chest)))
            throw TaskFailure.pause("same_chest");
        if ((mode == Mode.MINE || mode == Mode.ORDER)
                && (profile.minY > profile.maxY
                        || profile.maxY < mc.level.getMinBuildHeight()
                        || profile.minY >= mc.level.getMaxBuildHeight()))
            throw TaskFailure.pause("height");
        Set<Block> targets = Set.of();
        if (mode == Mode.MINE) targets = Targets.resolve(profile);
        if (mode == Mode.ORDER) {
            if (order == null || order.required.isEmpty())
                throw TaskFailure.pause("no_material_targets");
            var copy = profile.copy(profile.name);
            copy.oreTargets = order.targets();
            if (!copy.oreTargets.isEmpty()) targets = Targets.resolve(copy);
        }
        if (mode == Mode.FIELD) {
            if (field == null) throw TaskFailure.pause("field_invalid");
            var at = OreSurvey.pos(field.spec.origin());
            if (!mc.level.getWorldBorder().isWithinBounds(at) || mc.level.isOutsideBuildHeight(at))
                throw TaskFailure.pause("world");
            if (field.hauling()) {
                if (stock == null
                        || chest == null
                        || !stock.equals(OreSurvey.pos(field.spec.source()))
                        || !chest.equals(OreSurvey.pos(field.spec.destination())))
                    throw TaskFailure.pause("haul_chests");
            }
        }
        return new RunPlan(
                profile,
                home,
                chest,
                stock,
                table,
                targets,
                mode,
                order,
                field,
                profile.durationMinutes,
                0,
                request);
    }

    static BlockPos location(Minecraft mc, String encoded) {
        if (encoded == null || encoded.isBlank()) return null;
        return PositionCodec.decode(encoded)
                .filter(v -> v.isIn(mc.level))
                .map(WorldPosition::blockPos)
                .filter(
                        pos ->
                                !mc.level.isOutsideBuildHeight(pos)
                                        && mc.level.getWorldBorder().isWithinBounds(pos))
                .orElseThrow(() -> TaskFailure.pause("world"));
    }
}

package com.example.orepilot.client;

import com.example.orepilot.config.*;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Locale;
import java.util.Optional;

class ProfileActions {
    public void setHome() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            notifyPlayer(Component.translatable("message.orepilot.no_world"));
            return;
        }
        BlockPos home = minecraft.player.blockPosition();
        MiningProfile profile = profileFor(minecraft.level);
        profile.homePosition = PositionCodec.encode(minecraft.level, home);
        profile.craftingPosition = "";
        if (PositionCodec.decode(profile.chestPosition)
                .map(v -> v.blockPos().distSqr(home) > 1024)
                .orElse(false)) {
            profile.chestPosition = "";
            profile.registeredChest = false;
        }
        if (PositionCodec.decode(profile.depotOrigin)
                .map(v -> v.blockPos().distSqr(home) > 1024)
                .orElse(false)) profile.depotOrigin = "";
        if (PositionCodec.decode(profile.supplyPosition)
                .map(v -> v.blockPos().distSqr(home) > 1024)
                .orElse(false)) profile.supplyPosition = "";
        if (PositionCodec.decode(profile.furnacePosition)
                .map(v -> v.blockPos().distSqr(home) > 1024)
                .orElse(false)) profile.furnacePosition = "";
        MiningProfileStore.save();
        notifyPlayer(
                Component.translatable(
                        "message.orepilot.position_saved",
                        Component.translatable("position.orepilot.home"),
                        home.getX(),
                        home.getY(),
                        home.getZ()));
        autoDetectNearbyStations(minecraft.level, home, profile);
    }

    public void setChest() {
        setStorage(false);
    }

    public void setSupply() {
        setStorage(true);
    }

    private void setStorage(boolean supply) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            notifyPlayer(Component.translatable("message.orepilot.no_world"));
            return;
        }
        Optional<BlockPos> targeted =
                targetedBlock(minecraft, minecraft.player.getBlockReach())
                        .filter(pos -> StorageManager.isStorageBlock(minecraft.level, pos));
        if (targeted.isEmpty()) {
            notifyPlayer(Component.translatable("message.orepilot.target_storage"));
            return;
        }
        BlockPos position = targeted.get();
        MiningProfile profile = profileFor(minecraft.level);
        var other = PositionCodec.decode(supply ? profile.chestPosition : profile.supplyPosition);
        if (other.isPresent()
                && StorageManager.canonical(minecraft.level, other.get().blockPos())
                        .equals(StorageManager.canonical(minecraft.level, position))) {
            notifyPlayer(Component.translatable("error.orepilot.same_chest"));
            return;
        }
        try {
            var book = DepotBook.bind(profile);
            if (supply) {
                DepotBook.checkAccess(position);
                profile.supplyPosition = PositionCodec.encode(minecraft.level, position);
            } else {
                if (profile.homePosition.isBlank()) throw TaskFailure.pause("home");
                book.register(OreSurvey.point(position), "", false);
                book.save();
                profile.chestPosition = PositionCodec.encode(minecraft.level, position);
                profile.registeredChest = true;
                if (profile.depotOrigin.isBlank()) profile.depotOrigin = profile.homePosition;
            }
        } catch (TaskFailure failure) {
            notifyPlayer(failure.reason);
            return;
        }
        MiningProfileStore.save();
        notifyPlayer(
                Component.translatable(
                        "message.orepilot.position_saved",
                        Component.translatable(
                                supply ? "position.orepilot.supply" : "position.orepilot.chest"),
                        position.getX(),
                        position.getY(),
                        position.getZ()));
    }

    public void setCrafting() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            notifyPlayer(Component.translatable("message.orepilot.no_world"));
            return;
        }
        Optional<BlockPos> targeted =
                targetedBlock(minecraft, minecraft.player.getBlockReach())
                        .filter(
                                pos ->
                                        minecraft
                                                .level
                                                .getBlockState(pos)
                                                .is(Blocks.CRAFTING_TABLE));
        if (targeted.isEmpty()) {
            notifyPlayer(Component.translatable("message.orepilot.target_crafting"));
            return;
        }
        BlockPos position = targeted.get();
        MiningProfile profile = profileFor(minecraft.level);
        profile.craftingPosition = PositionCodec.encode(minecraft.level, position);
        MiningProfileStore.save();
        notifyPlayer(
                Component.translatable(
                        "message.orepilot.position_saved",
                        Component.translatable("position.orepilot.crafting"),
                        position.getX(),
                        position.getY(),
                        position.getZ()));
    }

    public void setFurnace() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            notifyPlayer(Component.translatable("message.orepilot.no_world"));
            return;
        }
        Optional<BlockPos> targeted =
                targetedBlock(minecraft, minecraft.player.getBlockReach())
                        .filter(pos -> IronBatch.supported(minecraft.level.getBlockState(pos)));
        if (targeted.isEmpty()) {
            notifyPlayer(Component.translatable("message.orepilot.target_furnace"));
            return;
        }
        BlockPos position = targeted.get();
        MiningProfile profile = profileFor(minecraft.level);
        profile.furnacePosition = PositionCodec.encode(minecraft.level, position);
        MiningProfileStore.save();
        notifyPlayer(
                Component.translatable(
                        "message.orepilot.position_saved",
                        Component.translatable("position.orepilot.furnace"),
                        position.getX(),
                        position.getY(),
                        position.getZ()));
    }

    public void clearFurnace() {
        currentProfile().furnacePosition = "";
        MiningProfileStore.save();
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void autoDetectStations() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            notifyPlayer(Component.translatable("message.orepilot.no_world"));
            return;
        }
        MiningProfile profile = profileFor(minecraft.level);
        Optional<WorldPosition> home = PositionCodec.decode(profile.homePosition);
        if (home.isEmpty() || !home.get().isIn(minecraft.level)) {
            notifyPlayer(Component.translatable("message.orepilot.detect_needs_home"));
            return;
        }
        autoDetectNearbyStations(minecraft.level, home.get().blockPos(), profile);
    }

    public void setInventoryThreshold(double value) {
        OrePilotConfig.INVENTORY_FULL_THRESHOLD.set(value);
        OrePilotConfig.save();
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void setMinimumHealth(double value) {
        OrePilotConfig.MINIMUM_HEALTH.set(value);
        OrePilotConfig.save();
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void setCombatStrategy(CombatStrategy strategy) {
        OrePilotConfig.COMBAT_STRATEGY.set(strategy);
        OrePilotConfig.save();
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void setExecutionPolicy(ExecutionPolicy policy) {
        OrePilotConfig.EXECUTION_POLICY.set(policy.current());
        OrePilotConfig.save();
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void listOres() {
        MiningProfile profile = currentProfile();
        notifyPlayer(
                Component.translatable(
                        "message.orepilot.ore_list", String.join(", ", profile.oreTargets)));
    }

    public void addOre(String value) {
        Optional<String> target = Targets.normalize(value);
        if (target.isEmpty()) {
            notifyPlayer(Component.translatable("message.orepilot.invalid_ore", value));
            return;
        }
        MiningProfile profile = currentProfile();
        if (!profile.oreTargets.contains(target.get())) {
            profile.oreTargets.add(target.get());
            MiningProfileStore.save();
        }
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void addOreFromCrosshair() {
        targetedBlockId(Minecraft.getInstance())
                .ifPresentOrElse(
                        id -> addOre(id.toString()),
                        () ->
                                notifyPlayer(
                                        Component.translatable(
                                                "message.orepilot.no_block_targeted")));
    }

    public void addBlacklist(String value) {
        Optional<String> target = Targets.normalize(value);
        if (target.isEmpty()) {
            notifyPlayer(Component.translatable("message.orepilot.invalid_target", value));
            return;
        }
        MiningProfile profile = currentProfile();
        if (!profile.oreBlacklist.contains(target.get())) {
            profile.oreBlacklist.add(target.get());
            MiningProfileStore.save();
        }
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void addBlacklistFromCrosshair() {
        targetedBlockId(Minecraft.getInstance())
                .ifPresentOrElse(
                        id -> addBlacklist(id.toString()),
                        () ->
                                notifyPlayer(
                                        Component.translatable(
                                                "message.orepilot.no_block_targeted")));
    }

    public void removeOre(String value) {
        MiningProfile profile = currentProfile();
        profile.oreTargets.remove(value.toLowerCase(Locale.ROOT));
        MiningProfileStore.save();
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void removeBlacklist(String value) {
        MiningProfile profile = currentProfile();
        profile.oreBlacklist.remove(value.toLowerCase(Locale.ROOT));
        MiningProfileStore.save();
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void setMiningHeight(int minY, int maxY) {
        MiningProfile profile = currentProfile();
        profile.minY = Math.min(minY, maxY);
        profile.maxY = Math.max(minY, maxY);
        MiningProfileStore.save();
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void listProfiles() {
        MiningProfile profile = currentProfile();
        String names =
                MiningProfileStore.list(profile.dimension).stream()
                        .map(value -> value.name + (value.name.equals(profile.name) ? "*" : ""))
                        .collect(java.util.stream.Collectors.joining(", "));
        notifyPlayer(Component.translatable("message.orepilot.profile_list", names));
    }

    public void createProfile(String name) {
        MiningProfile profile = currentProfile();
        if (!MiningProfileStore.create(profile.dimension, name)) {
            notifyPlayer(Component.translatable("message.orepilot.profile_create_failed"));
            return;
        }
        notifyPlayer(Component.translatable("message.orepilot.profile_activated", name));
    }

    public void activateProfile(String name) {
        MiningProfile profile = currentProfile();
        if (!MiningProfileStore.activate(profile.dimension, name)) {
            notifyPlayer(Component.translatable("message.orepilot.profile_not_found", name));
            return;
        }
        notifyPlayer(Component.translatable("message.orepilot.profile_activated", name));
    }

    public void deleteProfile(String name) {
        MiningProfile profile = currentProfile();
        if (!MiningProfileStore.delete(profile.dimension, name)) {
            notifyPlayer(Component.translatable("message.orepilot.profile_delete_failed"));
            return;
        }
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public MiningProfile currentProfile() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return new MiningProfile("minecraft:overworld");
        }
        return profileFor(minecraft.level);
    }

    private ClientLevel currentLevel;
    private String world;

    String world() {
        return world;
    }

    void disconnectProfiles() {
        currentLevel = null;
        world = null;
        DepotBook.reset();
        MiningProfileStore.clear();
    }

    private MiningProfile profileFor(ClientLevel level) {
        if (level != currentLevel) {
            currentLevel = level;
            world = ServerConsent.worldId(Minecraft.getInstance());
            MiningProfileStore.bind(world);
        }
        return MiningProfileStore.get(level.dimension().location().toString());
    }

    private void autoDetectNearbyStations(ClientLevel level, BlockPos home, MiningProfile profile) {
        int radius = OrePilotConfig.STORAGE_SCAN_RADIUS.get();
        Optional<BlockPos> chest =
                PositionCodec.decode(profile.chestPosition)
                        .filter(v -> profile.registeredChest)
                        .map(WorldPosition::blockPos)
                        .filter(pos -> StorageManager.isStorageBlock(level, pos));
        Optional<BlockPos> craftingTable = StorageManager.table(level, home, radius);
        if (chest.isEmpty() && craftingTable.isEmpty()) {
            notifyPlayer(Component.translatable("message.orepilot.auto_detect_none", radius));
            return;
        }
        if (chest.isEmpty())
            notifyPlayer(Component.translatable("message.orepilot.register_storage"));
        craftingTable
                .map(position -> PositionCodec.encode(level, position))
                .ifPresent(position -> profile.craftingPosition = position);
        MiningProfileStore.save();
        notifyPlayer(
                Component.translatable(
                        "message.orepilot.auto_detected_stations",
                        chest.map(BlockPos::toShortString).orElse("-"),
                        craftingTable.map(BlockPos::toShortString).orElse("-")));
    }

    private static Optional<BlockPos> targetedBlock(Minecraft minecraft, double maximumDistance) {
        if (minecraft.player == null
                || minecraft.hitResult == null
                || minecraft.hitResult.getType() != HitResult.Type.BLOCK) {
            return Optional.empty();
        }
        BlockPos position = ((BlockHitResult) minecraft.hitResult).getBlockPos();
        return minecraft.player.distanceToSqr(Vec3.atCenterOf(position))
                        <= maximumDistance * maximumDistance
                ? Optional.of(position)
                : Optional.empty();
    }

    private static Optional<ResourceLocation> targetedBlockId(Minecraft minecraft) {
        return targetedBlock(minecraft, minecraft.player.getBlockReach())
                .map(
                        position ->
                                ForgeRegistries.BLOCKS.getKey(
                                        minecraft.level.getBlockState(position).getBlock()))
                .filter(java.util.Objects::nonNull);
    }

    static void notifyPlayer(Component component) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            player.sendSystemMessage(
                    Component.translatable("message.orepilot.prefix").append(component));
        }
    }

    public void clearSupply() {
        currentProfile().supplyPosition = "";
        MiningProfileStore.save();
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void setFood(int count) {
        var profile = currentProfile();
        profile.autoResupplyFood = count > 0;
        if (count > 0) profile.minimumFoodCount = Math.min(256, count);
        MiningProfileStore.save();
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void setDuration(int minutes) {
        currentProfile().durationMinutes = Math.max(0, Math.min(1440, minutes));
        MiningProfileStore.save();
        notifyPlayer(Component.translatable("message.orepilot.timer", minutes));
    }

    public void preset(String value) {
        var profile = currentProfile();
        var targets =
                switch (value) {
                    case "all" -> java.util.List.of("#forge:ores");
                    case "iron" -> java.util.List.of("#forge:ores/iron");
                    case "diamond" -> java.util.List.of("#forge:ores/diamond");
                    case "logs" -> java.util.List.of("#minecraft:logs");
                    case "look" ->
                            targetedBlockId(Minecraft.getInstance())
                                    .map(id -> java.util.List.of(id.toString()))
                                    .orElse(java.util.List.of());
                    default -> java.util.List.<String>of();
                };
        if (targets.isEmpty()
                || targets.stream().anyMatch(raw -> Targets.normalize(raw).isEmpty())) {
            notifyPlayer(Component.translatable("error.orepilot.targets"));
            return;
        }
        String name = "quick_" + value;
        if (!MiningProfileStore.activate(profile.dimension, name))
            MiningProfileStore.create(profile.dimension, name);
        var selected = currentProfile();
        selected.oreTargets = new java.util.ArrayList<>(targets);
        selected.homePosition = profile.homePosition;
        selected.chestPosition = profile.chestPosition;
        selected.craftingPosition = profile.craftingPosition;
        selected.depotOrigin = profile.depotOrigin;
        selected.registeredChest = profile.registeredChest;
        selected.supplyPosition = profile.supplyPosition;
        selected.furnacePosition = profile.furnacePosition;
        selected.autoResupplyTools = !(value.equals("logs") || value.equals("look"));
        selected.durationMinutes = profile.durationMinutes;
        selected.stopWhenTargetsExhausted = value.equals("logs") || value.equals("look");
        MiningProfileStore.save();
        listOres();
    }
}

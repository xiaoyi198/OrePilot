package com.example.orepilot.client;

import com.example.orepilot.OrePilot;
import com.example.orepilot.client.BaritoneBridge.BaritoneException;
import com.example.orepilot.config.CombatStrategy;
import com.example.orepilot.config.ExecutionPolicy;
import com.example.orepilot.config.MiningProfile;
import com.example.orepilot.config.MiningProfileStore;
import com.example.orepilot.config.OrePilotConfig;
import com.example.orepilot.config.OrePilotConfig.ConfigReloadException;
import net.minecraft.ResourceLocationException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.tags.TagKey;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

public final class AutomationController {
    public static final AutomationController INSTANCE = new AutomationController();

    private static final Set<String> FORBIDDEN_ORES = Set.of(
            "minecraft:deepslate_copper_ore",
            "minecraft:deepslate_iron_ore",
            "minecraft:deepslate_gold_ore"
    );
    private static final int MAX_FIXED_CRAFTING_DISTANCE = 16;

    private final BaritoneBridge baritone = new BaritoneBridge();
    private final StorageProvider storageProvider = new StorageManager();
    private AutomationState state = AutomationState.IDLE;
    private DepositPhase depositPhase = DepositPhase.TRAVELING;
    private CraftPhase craftPhase = CraftPhase.TRAVELING;
    private SupplyPhase supplyPhase = SupplyPhase.TRAVELING;
    private SupplyKind supplyKind = SupplyKind.PICKAXE;
    private ResourceLocation customSupplyItem;
    private CraftPurpose craftPurpose = CraftPurpose.CHEST;
    private BlockPos lastMiningPosition;
    private BlockPos lastProgressPosition;
    private Mob combatTarget;
    private String lastError = "";
    private String activityMessage = "";
    private int stateTicks;
    private int phaseTicks;
    private int safeTicks;
    private int noProgressTicks;
    private int retries;
    private int lastInventoryItems;
    private int lastDepositableItems = -1;
    private boolean autoEating;
    private BlockPos storageAnchor;
    private BlockPos activeChestPosition;
    private BlockPos placementTarget;
    private BlockPos portableCraftingTable;
    private final Set<BlockPos> rejectedChests = new HashSet<>();

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null) {
            if (isRunning()) {
                resetForDisconnectedWorld();
            }
            return;
        }
        if (!isRunning()) {
            return;
        }

        stateTicks++;
        phaseTicks++;

        if (player.isDeadOrDying() || minecraft.screen instanceof DeathScreen) {
            if (state != AutomationState.RESPAWNING) {
                beginRespawn(minecraft, player);
            } else {
                tickRespawning(minecraft, player, level);
            }
            return;
        }
        if (state == AutomationState.RESPAWNING) {
            tickRespawning(minecraft, player, level);
            return;
        }
        if (player.getHealth() <= OrePilotConfig.MINIMUM_HEALTH.get() && state != AutomationState.RETREATING) {
            enterRetreat(minecraft, "low_health");
            return;
        }
        if (tickAutoEat(minecraft, player)) {
            return;
        }
        if (state != AutomationState.RETREATING && state != AutomationState.COMBAT
                && stateTicks % 10 == 0 && reactToHostiles(minecraft, player, level)) {
            return;
        }

        switch (state) {
            case MINING -> tickMining(minecraft, player);
            case COMBAT -> tickCombat(minecraft, player, level);
            case RETREATING -> tickRetreating(minecraft, player, level);
            case DEPOSITING -> tickDepositing(minecraft, player, level);
            case CRAFTING -> tickCrafting(minecraft, player, level);
            case SUPPLYING -> tickSupplying(minecraft, player, level);
            case RESUMING -> tickResuming(minecraft, player);
            default -> {
            }
        }
    }

    @SubscribeEvent
    public void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        resetForDisconnectedWorld();
    }

    public void start() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        ClientLevel level = minecraft.level;
        if (player == null || level == null) {
            notifyPlayer(Component.translatable("message.orepilot.no_world"));
            return;
        }
        if (isRunning()) {
            notifyPlayer(Component.translatable("message.orepilot.already_running"));
            return;
        }
        Optional<String> policyFailure = validateExecutionPolicy(minecraft);
        if (policyFailure.isPresent()) {
            enterError("policy: " + policyFailure.get());
            return;
        }
        MiningProfile profile = profileFor(level);
        Optional<WorldPosition> home = PositionCodec.decode(profile.homePosition);
        Optional<WorldPosition> chest = PositionCodec.decode(profile.chestPosition);
        if (home.isEmpty()) {
            enterError("home is not set; run /orepilot sethome");
            return;
        }
        if (chest.isEmpty()) {
            enterError("chest is not set; run /orepilot setchest");
            return;
        }
        if (!home.get().isIn(level) || !chest.get().isIn(level)) {
            enterError("home and chest must be in the current dimension");
            return;
        }
        try {
            baritone.connect();
        } catch (BaritoneException failure) {
            enterError(failure.getMessage());
            return;
        }
        lastMiningPosition = player.blockPosition();
        lastError = "";
        beginMining();
    }

    public void stop() {
        boolean wasRunning = isRunning();
        cancelBaritoneForStop();
        Minecraft minecraft = Minecraft.getInstance();
        releaseAutoEat(minecraft);
        if (minecraft.player != null && minecraft.player.isUsingItem()) {
            minecraft.player.stopUsingItem();
        }
        if (wasRunning) {
            closeOpenContainer(minecraft.player);
        }
        state = AutomationState.IDLE;
        combatTarget = null;
        stateTicks = 0;
        notifyPlayer(Component.translatable("message.orepilot.stopped"));
        OrePilot.LOGGER.info("OrePilot stopped");
    }

    public void pause() {
        if (!isRunning()) {
            notifyPlayer(Component.translatable("message.orepilot.not_running"));
            return;
        }
        cancelBaritoneForStop();
        Minecraft minecraft = Minecraft.getInstance();
        releaseAutoEat(minecraft);
        closeOpenContainer(minecraft.player);
        setState(AutomationState.PAUSED);
    }

    public void resume() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            notifyPlayer(Component.translatable("message.orepilot.no_world"));
            return;
        }
        if (state != AutomationState.PAUSED && state != AutomationState.ERROR) {
            notifyPlayer(Component.translatable("message.orepilot.not_paused"));
            return;
        }
        Optional<String> policyFailure = validateExecutionPolicy(minecraft);
        if (policyFailure.isPresent()) {
            enterError("policy: " + policyFailure.get());
            return;
        }
        try {
            baritone.connect();
        } catch (BaritoneException failure) {
            enterError(failure.getMessage());
            return;
        }
        lastError = "";
        if (inventoryNeedsDeposit(player)) {
            beginDeposit(minecraft, player);
        } else if (lastMiningPosition != null && !isWithinResumeRange(player, lastMiningPosition, 2)) {
            beginResume(minecraft);
        } else {
            beginMining();
        }
    }

    public void showStatus() {
        LocalPlayer player = Minecraft.getInstance().player;
        String occupancy = player == null ? "-" : String.format(
                Locale.ROOT, "%.0f%%", InventoryManager.occupiedRatio(player) * 100.0D
        );
        String health = player == null ? "-" : String.format(Locale.ROOT, "%.1f", player.getHealth());
        String error = lastError.isBlank() ? "-" : lastError;
        notifyPlayer(Component.translatable(
                "message.orepilot.status", stateComponent(state), occupancy, health, error
        ));
    }

    public void setHome() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            notifyPlayer(Component.translatable("message.orepilot.no_world"));
            return;
        }
        BlockPos home = minecraft.player.blockPosition();
        MiningProfile profile = profileFor(minecraft.level);
        profile.homePosition = PositionCodec.encode(minecraft.level, home);
        MiningProfileStore.save();
        notifyPlayer(Component.translatable(
                "message.orepilot.position_saved", Component.translatable("position.orepilot.home"),
                home.getX(), home.getY(), home.getZ()
        ));
        autoDetectNearbyStations(minecraft.level, home, profile);
    }

    public void setChest() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            notifyPlayer(Component.translatable("message.orepilot.no_world"));
            return;
        }
        Optional<BlockPos> targeted = targetedBlock(minecraft, 8.0D)
                .filter(pos -> StorageManager.isStorageBlock(minecraft.level, pos));
        if (targeted.isEmpty()) {
            notifyPlayer(Component.translatable("message.orepilot.target_storage"));
            return;
        }
        BlockPos position = targeted.get();
        MiningProfile profile = profileFor(minecraft.level);
        profile.chestPosition = PositionCodec.encode(minecraft.level, position);
        MiningProfileStore.save();
        notifyPlayer(Component.translatable(
                "message.orepilot.position_saved", Component.translatable("position.orepilot.chest"),
                position.getX(), position.getY(), position.getZ()
        ));
    }

    public void setCrafting() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.level == null) {
            notifyPlayer(Component.translatable("message.orepilot.no_world"));
            return;
        }
        Optional<BlockPos> targeted = targetedBlock(minecraft, 8.0D)
                .filter(pos -> minecraft.level.getBlockState(pos).is(Blocks.CRAFTING_TABLE));
        if (targeted.isEmpty()) {
            notifyPlayer(Component.translatable("message.orepilot.target_crafting"));
            return;
        }
        BlockPos position = targeted.get();
        MiningProfile profile = profileFor(minecraft.level);
        profile.craftingPosition = PositionCodec.encode(minecraft.level, position);
        MiningProfileStore.save();
        notifyPlayer(Component.translatable(
                "message.orepilot.position_saved", Component.translatable("position.orepilot.crafting"),
                position.getX(), position.getY(), position.getZ()
        ));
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
        OrePilotConfig.EXECUTION_POLICY.set(policy);
        OrePilotConfig.save();
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void reloadConfig() {
        boolean wasRunning = isRunning();
        if (wasRunning) {
            cancelBaritoneForStop();
            releaseAutoEat(Minecraft.getInstance());
            state = AutomationState.PAUSED;
        }
        try {
            OrePilotConfig.reloadFromDisk();
            notifyPlayer(Component.translatable("message.orepilot.config_reloaded"));
            if (wasRunning) {
                notifyPlayer(Component.translatable("message.orepilot.reload_paused"));
            }
        } catch (ConfigReloadException failure) {
            OrePilot.LOGGER.error("OrePilot config reload failed", failure);
            enterError(failure.getMessage());
        }
    }

    public void listOres() {
        MiningProfile profile = currentProfile();
        notifyPlayer(Component.translatable(
                "message.orepilot.ore_list", String.join(", ", profile.oreTargets)
        ));
    }

    public void addOre(String value) {
        Optional<String> target = normalizeTarget(value, true);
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
        targetedBlockId(Minecraft.getInstance()).ifPresentOrElse(
                id -> addOre(id.toString()),
                () -> notifyPlayer(Component.translatable("message.orepilot.no_block_targeted"))
        );
    }

    public void addBlacklist(String value) {
        Optional<String> target = normalizeTarget(value, false);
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
        targetedBlockId(Minecraft.getInstance()).ifPresentOrElse(
                id -> addBlacklist(id.toString()),
                () -> notifyPlayer(Component.translatable("message.orepilot.no_block_targeted"))
        );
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

    public void addCustomSupply(String value) {
        Optional<String> item = normalizeItem(value);
        if (item.isEmpty()) {
            notifyPlayer(Component.translatable("message.orepilot.invalid_item", value));
            return;
        }
        MiningProfile profile = currentProfile();
        if (!profile.customSupplyItems.contains(item.get())) {
            profile.customSupplyItems.add(item.get());
            MiningProfileStore.save();
        }
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void removeCustomSupply(String value) {
        MiningProfile profile = currentProfile();
        profile.customSupplyItems.remove(value.toLowerCase(Locale.ROOT));
        MiningProfileStore.save();
        notifyPlayer(Component.translatable("message.orepilot.config_saved"));
    }

    public void setCustomSupplyMinimum(int minimum) {
        MiningProfile profile = currentProfile();
        profile.minimumCustomSupplyCount = Math.max(1, Math.min(256, minimum));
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
        String names = MiningProfileStore.list(profile.dimension).stream()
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

    public AutomationState getState() {
        return state;
    }

    public String getLastError() {
        return lastError;
    }

    public String getActivityMessage() {
        return activityMessage;
    }

    public StorageManager.StorageSummary getStorageSummary(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null) {
            return new StorageManager.StorageSummary(0, 0);
        }
        BlockPos center = storageAnchor;
        if (center == null) {
            center = getConfiguredStorageAnchor().filter(position -> position.isIn(minecraft.level))
                    .map(WorldPosition::blockPos)
                    .orElse(null);
        }
        return center == null
                ? new StorageManager.StorageSummary(0, 0)
                : storageProvider.summarizeStorage(minecraft.level, minecraft.player, center);
    }

    public Optional<WorldPosition> getConfiguredStorageAnchor() {
        return currentProfile().chestPosition.isBlank()
                ? Optional.empty()
                : PositionCodec.decode(currentProfile().chestPosition);
    }

    public Optional<WorldPosition> getConfiguredHome() {
        return currentProfile().homePosition.isBlank()
                ? Optional.empty()
                : PositionCodec.decode(currentProfile().homePosition);
    }

    public Optional<WorldPosition> getConfiguredCraftingTable() {
        return currentProfile().craftingPosition.isBlank()
                ? Optional.empty()
                : PositionCodec.decode(currentProfile().craftingPosition);
    }

    public MiningProfile currentProfile() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return new MiningProfile("minecraft:overworld");
        }
        return profileFor(minecraft.level);
    }

    private static MiningProfile profileFor(ClientLevel level) {
        return MiningProfileStore.get(level.dimension().location().toString());
    }

    private Optional<WorldPosition> configuredCraftingTable(ClientLevel level) {
        return PositionCodec.decode(profileFor(level).craftingPosition)
                .filter(position -> position.isIn(level))
                .filter(position -> level.getBlockState(position.blockPos()).is(Blocks.CRAFTING_TABLE));
    }

    private Optional<BlockPos> nearbyCraftingTable(ClientLevel level, LocalPlayer player) {
        Optional<WorldPosition> configured = configuredCraftingTable(level);
        if (configured.isPresent() && isNear(player, configured.get().blockPos(),
                MAX_FIXED_CRAFTING_DISTANCE)) {
            return configured.map(WorldPosition::blockPos);
        }
        if (portableCraftingTable != null
                && level.getBlockState(portableCraftingTable).is(Blocks.CRAFTING_TABLE)
                && isNear(player, portableCraftingTable, MAX_FIXED_CRAFTING_DISTANCE)) {
            return Optional.of(portableCraftingTable);
        }
        return Optional.empty();
    }

    private Optional<BlockPos> preferredCraftingTable(ClientLevel level, LocalPlayer player) {
        Optional<BlockPos> nearby = nearbyCraftingTable(level, player);
        if (nearby.isPresent()) {
            return nearby;
        }
        Optional<WorldPosition> configured = configuredCraftingTable(level);
        if (configured.isPresent()) {
            return configured.map(WorldPosition::blockPos);
        }
        return portableCraftingTable != null
                && level.getBlockState(portableCraftingTable).is(Blocks.CRAFTING_TABLE)
                ? Optional.of(portableCraftingTable)
                : Optional.empty();
    }

    private void tickMining(Minecraft minecraft, LocalPlayer player) {
        MiningProfile profile = currentProfile();
        if (needsSupply(profile, player)) {
            beginSupply(minecraft, player);
            return;
        }
        if (inventoryNeedsDeposit(player)) {
            beginDeposit(minecraft, player);
            return;
        }
        if (stateTicks > 100 && stateTicks % 40 == 0) {
            try {
                if (!baritone.isPathing()) {
                    if (profile.stopWhenTargetsExhausted) {
                        completeTask();
                    } else {
                        startMiningCommand();
                    }
                    return;
                }
            } catch (BaritoneException failure) {
                enterError(failure.getMessage());
                return;
            }
        }
        if (stateTicks % 20 != 0) {
            return;
        }

        int inventoryItems = player.getInventory().items.stream().mapToInt(ItemStack::getCount).sum();
        BlockPos position = player.blockPosition();
        if (!position.equals(lastProgressPosition) || inventoryItems != lastInventoryItems) {
            lastProgressPosition = position;
            lastInventoryItems = inventoryItems;
            noProgressTicks = 0;
            retries = 0;
            return;
        }
        noProgressTicks += 20;
        if (noProgressTicks < 600) {
            return;
        }
        noProgressTicks = 0;
        retries++;
        if (retries > OrePilotConfig.MAX_RETRIES.get()) {
            enterError("Baritone made no mining progress after " + retries + " attempts");
            return;
        }
        OrePilot.LOGGER.warn("Mining made no progress; retry {}/{}", retries, OrePilotConfig.MAX_RETRIES.get());
        startMiningCommand();
    }

    private boolean needsSupply(MiningProfile profile, LocalPlayer player) {
        if (profile.autoResupplyTools && !InventoryManager.hasUsablePickaxe(player, 20)) {
            supplyKind = SupplyKind.PICKAXE;
            return true;
        }
        if (profile.autoResupplyFood
                && InventoryManager.countFood(player) < profile.minimumFoodCount) {
            supplyKind = SupplyKind.FOOD;
            return true;
        }
        if (profile.customSupplyItems != null) {
            for (String configured : profile.customSupplyItems) {
                Optional<ResourceLocation> itemId = parseResourceLocation(configured);
                if (itemId.isEmpty()) {
                    continue;
                }
                net.minecraft.world.item.Item item = ForgeRegistries.ITEMS.getValue(itemId.get());
                if (item != null
                        && InventoryManager.countItem(player, item) < profile.minimumCustomSupplyCount) {
                    customSupplyItem = itemId.get();
                    supplyKind = SupplyKind.CUSTOM;
                    return true;
                }
            }
        }
        return false;
    }

    private void beginSupply(Minecraft minecraft, LocalPlayer player) {
        if (minecraft.level == null) {
            return;
        }
        if (state == AutomationState.MINING) {
            lastMiningPosition = player.blockPosition();
        }
        Optional<WorldPosition> home = PositionCodec.decode(profileFor(minecraft.level).homePosition);
        if (home.isEmpty() || !home.get().isIn(minecraft.level)) {
            enterError("automatic supply needs a home position in this dimension");
            return;
        }
        cancelBaritoneForStop();
        closeOpenContainer(player);
        activityMessage = Component.translatable(supplyKind == SupplyKind.PICKAXE
                ? "activity.orepilot.supply_pickaxe"
                : supplyKind == SupplyKind.FOOD
                ? "activity.orepilot.supply_food"
                : "activity.orepilot.supply_custom").getString();
        supplyPhase = SupplyPhase.TRAVELING;
        setState(AutomationState.SUPPLYING);
        navigate(home.get().blockPos(), 3);
    }

    private void tickSupplying(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        Optional<WorldPosition> home = PositionCodec.decode(profileFor(level).homePosition);
        if (home.isEmpty() || !home.get().isIn(level)) {
            enterError("automatic supply cannot find home in this dimension");
            return;
        }
        if (supplyPhase == SupplyPhase.TRAVELING) {
            if (!isNear(player, home.get().blockPos(), 3)) {
                tickNavigation(home.get().blockPos(), 3);
                return;
            }
            cancelBaritoneForStop();
            activityMessage = Component.translatable("activity.orepilot.checking_supply").getString();
            supplyPhase = SupplyPhase.CHECKING;
        }

        if (supplyKind == SupplyKind.PICKAXE
                && InventoryManager.hasUsablePickaxe(player, 20)) {
            finishSupply(minecraft);
            return;
        }
        if (supplyKind == SupplyKind.FOOD
                && InventoryManager.countFood(player) >= profileFor(level).minimumFoodCount) {
            finishSupply(minecraft);
            return;
        }
        if (supplyKind == SupplyKind.CUSTOM
                && customSupplyItem != null
                && ForgeRegistries.ITEMS.getValue(customSupplyItem) != null
                && InventoryManager.countItem(player, ForgeRegistries.ITEMS.getValue(customSupplyItem))
                >= profileFor(level).minimumCustomSupplyCount) {
            finishSupply(minecraft);
            return;
        }
        if (supplyKind == SupplyKind.PICKAXE
                && preparePortablePickaxeCrafting(player, level)) {
            return;
        }
        if (supplyPhase != SupplyPhase.CHECKING) {
            return;
        }

        Optional<BlockPos> table = preferredCraftingTable(level, player);
        BlockPos tablePosition = table.orElse(null);
        if (tablePosition == null || !level.getBlockState(tablePosition).is(Blocks.CRAFTING_TABLE)) {
            pauseWithReason("automatic supply needs a configured crafting table");
            return;
        }
        Optional<? extends Recipe<?>> recipe = findSupplyRecipe(level, player, supplyKind);
        if (recipe.isEmpty()) {
            pauseWithReason(missingSupplyMessage(level, player, supplyKind));
            return;
        }
        craftPurpose = supplyKind == SupplyKind.PICKAXE
                ? CraftPurpose.PICKAXE
                : supplyKind == SupplyKind.FOOD ? CraftPurpose.FOOD : CraftPurpose.CUSTOM;
        setState(AutomationState.CRAFTING);
        setCraftPhase(CraftPhase.TRAVELING);
        navigate(tablePosition, 3);
    }

    private boolean preparePortablePickaxeCrafting(LocalPlayer player, ClientLevel level) {
        boolean hasUsableTable = nearbyCraftingTable(level, player).isPresent();
        boolean needsPortableTable = !hasUsableTable
                && (portableCraftingTable == null
                || !level.getBlockState(portableCraftingTable).is(Blocks.CRAFTING_TABLE));
        if (InventoryManager.countItem(player, Items.STICK) < 2
                && InventoryManager.countPlanks(player) < 2) {
            if (InventoryManager.countLogs(player) > 0) {
                beginPortableCrafting(CraftPurpose.PLANKS);
            } else {
                pauseWithReason(Component.translatable("error.orepilot.portable_sticks_needed").getString());
            }
            return true;
        }
        if (InventoryManager.countItem(player, Items.STICK) < 2) {
            beginPortableCrafting(CraftPurpose.STICKS);
            return true;
        }
        if (!needsPortableTable) {
            return false;
        }
        if (InventoryManager.countItem(player, Items.CRAFTING_TABLE) > 0) {
            beginPortableTablePlacement(level, player);
            return true;
        }
        if (InventoryManager.countPlanks(player) < 4) {
            if (InventoryManager.countLogs(player) > 0) {
                beginPortableCrafting(CraftPurpose.PLANKS);
            } else {
                pauseWithReason(Component.translatable("error.orepilot.portable_table_needed").getString());
            }
            return true;
        }
        beginPortableCrafting(CraftPurpose.CRAFTING_TABLE);
        return true;
    }

    private void advancePortablePickaxePreparation(LocalPlayer player, ClientLevel level) {
        if (InventoryManager.countItem(player, Items.STICK) < 2) {
            beginPortableCrafting(CraftPurpose.STICKS);
            return;
        }
        if (nearbyCraftingTable(level, player).isPresent()) {
            craftPurpose = CraftPurpose.PICKAXE;
            setCraftPhase(CraftPhase.TRAVELING);
            return;
        }
        if (InventoryManager.countItem(player, Items.CRAFTING_TABLE) > 0) {
            beginPortableTablePlacement(level, player);
        } else if (InventoryManager.countPlanks(player) >= 4) {
            beginPortableCrafting(CraftPurpose.CRAFTING_TABLE);
        } else if (InventoryManager.countLogs(player) > 0) {
            beginPortableCrafting(CraftPurpose.PLANKS);
        } else {
            pauseWithReason(Component.translatable("error.orepilot.portable_table_needed").getString());
        }
    }

    private void beginPortableCrafting(CraftPurpose purpose) {
        craftPurpose = purpose;
        activityMessage = Component.translatable("activity.orepilot.portable_crafting").getString();
        setState(AutomationState.CRAFTING);
        setCraftPhase(CraftPhase.TRAVELING);
    }

    private void beginPortableTablePlacement(ClientLevel level, LocalPlayer player) {
        placementTarget = findPortablePlacement(level, player).orElse(null);
        if (placementTarget == null) {
            pauseWithReason(Component.translatable("error.orepilot.no_portable_placement").getString());
            return;
        }
        craftPurpose = CraftPurpose.CRAFTING_TABLE;
        activityMessage = Component.translatable("activity.orepilot.portable_crafting").getString();
        setState(AutomationState.CRAFTING);
        setCraftPhase(CraftPhase.PLACING_TABLE);
    }

    private void finishSupply(Minecraft minecraft) {
        cancelBaritoneForStop();
        beginResume(minecraft);
    }

    private void tickDepositing(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        if (storageAnchor == null) {
            enterError("storage anchor is not configured");
            return;
        }

        switch (depositPhase) {
            case TRAVELING -> {
                BlockPos destination = activeChestPosition != null ? activeChestPosition : placementTarget;
                if (destination == null) {
                    prepareNextStorageDestination(minecraft, player, level);
                    return;
                }
                if (activeChestPosition != null && !StorageManager.isStorageBlock(level, activeChestPosition)) {
                    storageProvider.findNearestStorage(level, activeChestPosition, 3)
                            .filter(candidate -> !rejectedChests.contains(candidate))
                            .ifPresentOrElse(candidate -> activeChestPosition = candidate,
                                    () -> activeChestPosition = null);
                    if (activeChestPosition == null) {
                        prepareNextStorageDestination(minecraft, player, level);
                        return;
                    }
                    destination = activeChestPosition;
                }
                if (placementTarget != null && !level.getBlockState(placementTarget).canBeReplaced()
                        && !(level.getBlockState(placementTarget).getBlock() instanceof ChestBlock)) {
                    placementTarget = null;
                    prepareNextStorageDestination(minecraft, player, level);
                    return;
                }
                if (isNear(player, destination, 2)) {
                    cancelBaritoneForStop();
                    if (activeChestPosition != null
                            && StorageManager.isStorageBlock(level, activeChestPosition)) {
                        setDepositPhase(DepositPhase.OPENING);
                    } else if (placementTarget != null) {
                        setDepositPhase(DepositPhase.PLACING);
                    } else {
                        prepareNextStorageDestination(minecraft, player, level);
                    }
                } else {
                    tickNavigation(destination, 3);
                }
            }
            case OPENING -> tickOpenChest(minecraft, player, level, activeChestPosition);
            case TRANSFERRING -> tickTransfer(minecraft, player, level);
            case PLACING -> tickPlaceChest(minecraft, player, level, placementTarget);
        }
    }

    private void tickOpenChest(Minecraft minecraft, LocalPlayer player, ClientLevel level, BlockPos chestPosition) {
        if (player.containerMenu != player.inventoryMenu) {
            setDepositPhase(DepositPhase.TRANSFERRING);
            lastDepositableItems = InventoryManager.countDepositableItems(player);
            return;
        }
        if (chestPosition == null || !StorageManager.isStorageBlock(level, chestPosition)) {
            Optional<BlockPos> nearby = chestPosition == null
                    ? Optional.empty()
                    : storageProvider.findNearestStorage(level, chestPosition, 3)
                    .filter(candidate -> !rejectedChests.contains(candidate));
            if (nearby.isPresent()) {
                activeChestPosition = nearby.get();
                phaseTicks = 0;
                return;
            }
            enterError("no chest was found near the selected storage position");
            return;
        }
        if (!isNear(player, chestPosition, 2)) {
            setDepositPhase(DepositPhase.TRAVELING);
            navigate(chestPosition, 1);
            return;
        }
        if (phaseTicks > 100) {
            enterError("chest did not open; the server may have rejected the interaction");
            return;
        }
        if (phaseTicks % 20 == 1 && minecraft.gameMode != null) {
            storageProvider.openContainerHit(level, player, chestPosition)
                    .ifPresent(hit -> minecraft.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, hit));
        }
    }

    private void tickTransfer(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        if (player.containerMenu == player.inventoryMenu) {
            if (phaseTicks > 20) {
                enterError("chest menu closed while depositing");
            }
            return;
        }
        int depositableItems = InventoryManager.countDepositableItems(player);
        if (depositableItems == 0) {
            player.closeContainer();
            beginResume(minecraft);
            return;
        }
        if (depositableItems < lastDepositableItems) {
            lastDepositableItems = depositableItems;
            phaseTicks = 0;
        } else if (phaseTicks > 80) {
            player.closeContainer();
            if (activeChestPosition != null) {
                rejectChestAndAdjacent(level, activeChestPosition);
            }
            prepareNextStorageDestination(minecraft, player, level);
            return;
        }
        if (phaseTicks % 3 == 0) {
            OptionalInt menuSlot = storageProvider.nextTransferSlot(player.containerMenu, player);
            menuSlot.ifPresent(slot -> storageProvider.transferNext(
                    minecraft, player, player.containerMenu, slot
            ));
        }
    }

    private void tickPlaceChest(Minecraft minecraft, LocalPlayer player, ClientLevel level, BlockPos target) {
        if (target == null) {
            prepareNextStorageDestination(minecraft, player, level);
            return;
        }
        if (StorageManager.isStorageBlock(level, target)) {
            activeChestPosition = target;
            placementTarget = null;
            setDepositPhase(DepositPhase.OPENING);
            return;
        }
        if (phaseTicks > 100) {
            enterError("chest placement was rejected; place one manually and run /orepilot resume");
            return;
        }
        OptionalInt hotbarChest = InventoryManager.findHotbarChest(player);
        if (hotbarChest.isEmpty()) {
            if (InventoryManager.countItem(player, Items.CHEST) == 0) {
                beginCraftChest(minecraft, player, level);
                return;
            }
            InventoryManager.moveChestToHotbar(minecraft, player);
            return;
        }
        player.getInventory().selected = hotbarChest.getAsInt();
        if (phaseTicks % 10 != 1 || minecraft.gameMode == null) {
            return;
        }
        Optional<BlockHitResult> placement = placementHit(level, target);
        if (placement.isEmpty()) {
            enterError("no sturdy adjacent block exists for placing the configured chest");
            return;
        }
        minecraft.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, placement.get());
    }

    private void tickCrafting(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        if (isPortableSetupPurpose(craftPurpose)) {
            tickPortableCrafting(minecraft, player, level);
            return;
        }
        BlockPos tablePosition = preferredCraftingTable(level, player).orElse(null);
        if (tablePosition == null) {
            enterError("crafting table is not configured in this dimension");
            return;
        }
        switch (craftPhase) {
            case TRAVELING -> {
                if (isNear(player, tablePosition, 3)) {
                    cancelBaritoneForStop();
                    if (!level.getBlockState(tablePosition).is(Blocks.CRAFTING_TABLE)) {
                        enterError("configured crafting table is missing; place it or run /orepilot setcrafting");
                    } else {
                        setCraftPhase(CraftPhase.OPENING);
                    }
                } else {
                    tickNavigation(tablePosition, 3);
                }
            }
            case OPENING -> tickOpenCrafting(minecraft, player, tablePosition);
            case REQUESTING_RECIPE -> requestCraftingRecipe(minecraft, player);
            case TAKING_RESULT -> takeCraftedResult(minecraft, player);
            case PLACING_TABLE -> tickPlacePortableCraftingTable(minecraft, player, level);
        }
    }

    private void tickPortableCrafting(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        if (craftPurpose == CraftPurpose.CRAFTING_TABLE
                && craftPhase == CraftPhase.PLACING_TABLE) {
            tickPlacePortableCraftingTable(minecraft, player, level);
            return;
        }
        if (player.containerMenu != player.inventoryMenu) {
            closeOpenContainer(player);
        }
        if (craftPhase == CraftPhase.TRAVELING) {
            cancelBaritoneForStop();
            setCraftPhase(CraftPhase.REQUESTING_RECIPE);
        }
        if (craftPhase == CraftPhase.REQUESTING_RECIPE) {
            requestPortableCraftingRecipe(minecraft, player, level);
        } else if (craftPhase == CraftPhase.TAKING_RESULT) {
            takePortableCraftedResult(minecraft, player, level);
        }
    }

    private void requestPortableCraftingRecipe(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        if (minecraft.gameMode == null || player.containerMenu != player.inventoryMenu) {
            pauseWithReason(Component.translatable("error.orepilot.portable_inventory_closed").getString());
            return;
        }
        Optional<? extends Recipe<?>> recipe = findPortableRecipe(level, player, craftPurpose);
        if (recipe.isEmpty()) {
            pauseWithReason(portableCraftingMessage(level, craftPurpose));
            return;
        }
        minecraft.gameMode.handlePlaceRecipe(player.inventoryMenu.containerId, recipe.get(), false);
        setCraftPhase(CraftPhase.TAKING_RESULT);
    }

    private void takePortableCraftedResult(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        if (player.inventoryMenu.getSlot(0).hasItem() && phaseTicks >= 2) {
            InventoryManager.quickMove(minecraft, player, player.inventoryMenu, 0);
            phaseTicks = 0;
        }
        if (!portableCraftingComplete(player, craftPurpose)) {
            if (phaseTicks > 80) {
                pauseWithReason(portableCraftingMessage(level, craftPurpose));
            }
            return;
        }
        switch (craftPurpose) {
            case PLANKS -> {
                advancePortablePickaxePreparation(player, level);
            }
            case STICKS -> advancePortablePickaxePreparation(player, level);
            case CRAFTING_TABLE -> {
                placementTarget = findPortablePlacement(level, player).orElse(null);
                if (placementTarget == null) {
                    pauseWithReason(Component.translatable("error.orepilot.no_portable_placement").getString());
                } else {
                    setCraftPhase(CraftPhase.PLACING_TABLE);
                }
            }
            default -> {
            }
        }
    }

    private void tickPlacePortableCraftingTable(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        if (placementTarget == null) {
            placementTarget = findPortablePlacement(level, player).orElse(null);
        }
        if (placementTarget == null) {
            pauseWithReason(Component.translatable("error.orepilot.no_portable_placement").getString());
            return;
        }
        if (level.getBlockState(placementTarget).is(Blocks.CRAFTING_TABLE)) {
            portableCraftingTable = placementTarget;
            placementTarget = null;
            craftPurpose = CraftPurpose.PICKAXE;
            setCraftPhase(CraftPhase.TRAVELING);
            return;
        }
        if (!isNear(player, placementTarget, 3)) {
            tickNavigation(placementTarget, 2);
            return;
        }
        OptionalInt hotbarTable = InventoryManager.findHotbarCraftingTable(player);
        if (hotbarTable.isEmpty()) {
            if (InventoryManager.countItem(player, Items.CRAFTING_TABLE) == 0) {
                pauseWithReason(Component.translatable("error.orepilot.no_crafting_table").getString());
                return;
            }
            InventoryManager.moveCraftingTableToHotbar(minecraft, player);
            return;
        }
        player.getInventory().selected = hotbarTable.getAsInt();
        if (phaseTicks % 10 != 1 || minecraft.gameMode == null) {
            return;
        }
        Optional<BlockHitResult> placement = placementHit(level, placementTarget);
        if (placement.isEmpty()) {
            pauseWithReason(Component.translatable("error.orepilot.no_portable_placement").getString());
            return;
        }
        minecraft.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, placement.get());
    }

    private void tickOpenCrafting(Minecraft minecraft, LocalPlayer player, BlockPos tablePosition) {
        if (player.containerMenu instanceof CraftingMenu) {
            setCraftPhase(CraftPhase.REQUESTING_RECIPE);
            return;
        }
        if (phaseTicks > 100) {
            enterError("crafting table did not open; open it manually, then run /orepilot resume");
            return;
        }
        if (phaseTicks % 20 == 1 && minecraft.gameMode != null) {
            minecraft.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(
                    Vec3.atCenterOf(tablePosition), Direction.UP, tablePosition, false
            ));
        }
    }

    private void requestCraftingRecipe(Minecraft minecraft, LocalPlayer player) {
        if (!(player.containerMenu instanceof CraftingMenu craftingMenu) || minecraft.level == null
                || minecraft.gameMode == null) {
            enterError("crafting menu closed before the recipe was requested");
            return;
        }
        Optional<? extends Recipe<?>> recipe;
        if (craftPurpose == CraftPurpose.CHEST) {
            recipe = minecraft.level.getRecipeManager()
                    .byKey(new ResourceLocation("minecraft", "chest"));
        } else {
            recipe = findSupplyRecipe(minecraft.level, player, supplyKind);
        }
        if (recipe.isEmpty()) {
            if (craftPurpose == CraftPurpose.CHEST) {
                enterError("minecraft:chest recipe is unavailable on this server");
            } else {
                pauseWithReason(missingSupplyMessage(minecraft.level, player, supplyKind));
            }
            return;
        }
        minecraft.gameMode.handlePlaceRecipe(craftingMenu.containerId, recipe.get(), false);
        setCraftPhase(CraftPhase.TAKING_RESULT);
    }

    private void takeCraftedResult(Minecraft minecraft, LocalPlayer player) {
        if (craftPurpose == CraftPurpose.CHEST && InventoryManager.countItem(player, Items.CHEST) > 0) {
            finishChestCrafting(minecraft, player);
            return;
        }
        if (craftPurpose == CraftPurpose.PICKAXE
                && InventoryManager.hasUsablePickaxe(player, 20)) {
            finishSupply(minecraft);
            return;
        }
        if (craftPurpose == CraftPurpose.FOOD
                && InventoryManager.countFood(player) >= currentProfile().minimumFoodCount) {
            finishSupply(minecraft);
            return;
        }
        if (craftPurpose == CraftPurpose.CUSTOM
                && customSupplyItem != null
                && ForgeRegistries.ITEMS.getValue(customSupplyItem) != null
                && InventoryManager.countItem(player, ForgeRegistries.ITEMS.getValue(customSupplyItem))
                >= currentProfile().minimumCustomSupplyCount) {
            finishSupply(minecraft);
            return;
        }
        if (!(player.containerMenu instanceof CraftingMenu craftingMenu)) {
            enterError("crafting menu closed before the crafted item was collected");
            return;
        }
        if (phaseTicks > 120) {
            if (craftPurpose == CraftPurpose.CHEST) {
                enterError("automatic chest crafting was rejected; craft/place a chest manually and run /orepilot resume");
            } else {
                pauseWithReason(missingSupplyMessage(minecraft.level, player, supplyKind));
            }
            return;
        }
        if (phaseTicks >= 5 && phaseTicks % 10 == 5 && craftingMenu.getSlot(0).hasItem()) {
            InventoryManager.quickMove(minecraft, player, craftingMenu, 0);
            if (craftPurpose == CraftPurpose.FOOD || craftPurpose == CraftPurpose.CUSTOM) {
                setCraftPhase(CraftPhase.REQUESTING_RECIPE);
            }
        }
    }

    private void finishChestCrafting(Minecraft minecraft, LocalPlayer player) {
        player.closeContainer();
        setState(AutomationState.DEPOSITING);
        setDepositPhase(DepositPhase.TRAVELING);
        prepareNextStorageDestination(minecraft, player, minecraft.level);
    }

    private void tickResuming(Minecraft minecraft, LocalPlayer player) {
        if (lastMiningPosition == null || isWithinResumeRange(player, lastMiningPosition, 2)) {
            cancelBaritoneForStop();
            beginMining();
            return;
        }
        tickNavigation(lastMiningPosition, 2);
    }

    private void beginRespawn(Minecraft minecraft, LocalPlayer player) {
        if (!OrePilotConfig.AUTO_REVIVE.get()) {
            enterError("player died and automatic respawn is disabled");
            return;
        }
        if (state == AutomationState.MINING || state == AutomationState.COMBAT
                || state == AutomationState.DEPOSITING || state == AutomationState.CRAFTING
                || state == AutomationState.SUPPLYING) {
            lastMiningPosition = player.blockPosition();
        }
        cancelBaritoneForStop();
        closeOpenContainer(player);
        setState(AutomationState.RESPAWNING);
    }

    private void tickRespawning(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        if (player.isDeadOrDying() || minecraft.screen instanceof DeathScreen) {
            if (phaseTicks % 20 == 1 && minecraft.screen instanceof DeathScreen) {
                player.respawn();
                minecraft.setScreen(null);
            }
            return;
        }
        Optional<WorldPosition> home = PositionCodec.decode(profileFor(level).homePosition);
        if (home.isEmpty() || !home.get().isIn(level)) {
            enterError("respawned, but home is missing or in another dimension");
            return;
        }
        BlockPos homePosition = home.get().blockPos();
        if (!isNear(player, homePosition, 3)) {
            tickNavigation(homePosition, 3);
            return;
        }
        cancelBaritoneForStop();
        continueAfterSafety(minecraft, player);
    }

    private void tickCombat(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        if (stateTicks > OrePilotConfig.COMBAT_TIMEOUT_SECONDS.get() * 20) {
            enterRetreat(minecraft, "combat_timeout");
            return;
        }
        double radius = OrePilotConfig.HOSTILE_RADIUS.get();
        if (combatTarget != null && (!combatTarget.isAlive()
                || combatTarget.distanceToSqr(player) > radius * radius * 4.0D
                || (stateTicks % 10 == 0 && !canReachPlayer(combatTarget, player)))) {
            combatTarget = null;
        }
        if (combatTarget == null && (safeTicks == 0 || stateTicks % 10 == 0)) {
            combatTarget = nearestHostile(player, level).orElse(null);
        }
        if (combatTarget == null) {
            safeTicks++;
            if (safeTicks >= 40) {
                continueAfterSafety(minecraft, player);
            }
            return;
        }
        safeTicks = 0;
        if (InventoryManager.selectWeapon(player).isEmpty()
                && InventoryManager.moveWeaponToHotbar(minecraft, player)) {
            return;
        }
        double distanceSquared = combatTarget.distanceToSqr(player);
        if (distanceSquared > 12.25D) {
            if (stateTicks % 20 == 1) {
                try {
                    baritone.navigateNear(combatTarget.blockPosition(), 2);
                } catch (BaritoneException failure) {
                    enterError(failure.getMessage());
                }
            }
            return;
        }
        if (player.getAttackStrengthScale(0.0F) >= 0.9F && player.hasLineOfSight(combatTarget)
                && minecraft.gameMode != null) {
            minecraft.gameMode.attack(player, combatTarget);
            player.swing(InteractionHand.MAIN_HAND);
        }
    }

    private void tickRetreating(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        Optional<WorldPosition> configuredHome = PositionCodec.decode(profileFor(level).homePosition);
        if (configuredHome.isEmpty() || !configuredHome.get().isIn(level)) {
            enterError("home is missing or in another dimension; OrePilot stopped for safety");
            return;
        }
        BlockPos home = configuredHome.get().blockPos();
        if (!isNear(player, home, 3)) {
            tickNavigation(home, 3);
            return;
        }
        cancelBaritoneForStop();
        if (nearestHostile(player, level).isPresent()) {
            safeTicks = 0;
        } else {
            safeTicks++;
        }
        float recoveryHealth = (float) Math.min(player.getMaxHealth(), OrePilotConfig.MINIMUM_HEALTH.get() + 2.0D);
        if (safeTicks >= 40 && player.getHealth() >= recoveryHealth) {
            continueAfterSafety(minecraft, player);
            return;
        }
        if (stateTicks > OrePilotConfig.PATH_TIMEOUT_SECONDS.get() * 20) {
            enterError("retreat reached home but safety/health did not recover before timeout");
        }
    }

    private boolean reactToHostiles(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        Optional<Mob> hostile = nearestHostile(player, level);
        if (hostile.isEmpty()) {
            return false;
        }
        CombatStrategy strategy = OrePilotConfig.COMBAT_STRATEGY.get();
        if (strategy == CombatStrategy.IGNORE) {
            return false;
        }
        if (strategy == CombatStrategy.RETREAT) {
            enterRetreat(minecraft, "hostile_detected");
        } else {
            if (state == AutomationState.MINING) {
                lastMiningPosition = player.blockPosition();
            }
            cancelBaritoneForStop();
            closeOpenContainer(player);
            combatTarget = hostile.get();
            safeTicks = 0;
            setState(AutomationState.COMBAT);
        }
        return true;
    }

    private Optional<Mob> nearestHostile(LocalPlayer player, ClientLevel level) {
        double radius = OrePilotConfig.HOSTILE_RADIUS.get();
        List<Mob> candidates = level.getEntitiesOfClass(
                        Mob.class,
                        player.getBoundingBox().inflate(radius),
                        mob -> mob instanceof Enemy && mob.isAlive() && !mob.isAlliedTo(player)
                );
        candidates.sort(Comparator.comparingDouble(player::distanceToSqr));
        return candidates.stream().filter(mob -> canReachPlayer(mob, player)).findFirst();
    }

    private static boolean canReachPlayer(Mob mob, LocalPlayer player) {
        Path path = mob.getNavigation().createPath(player, 1);
        return path != null && path.canReach();
    }

    private boolean tickAutoEat(Minecraft minecraft, LocalPlayer player) {
        if (!OrePilotConfig.AUTO_EAT.get()
                || player.getFoodData().getFoodLevel() > OrePilotConfig.EAT_AT_HUNGER.get()) {
            releaseAutoEat(minecraft);
            return false;
        }
        if (player.isUsingItem()) {
            autoEating = true;
            minecraft.options.keyUse.setDown(true);
            return true;
        }
        if (player.containerMenu != player.inventoryMenu || minecraft.gameMode == null) {
            releaseAutoEat(minecraft);
            return false;
        }
        OptionalInt food = InventoryManager.findHotbarFood(player);
        if (food.isEmpty()) {
            return InventoryManager.moveFoodToHotbar(minecraft, player);
        }
        player.getInventory().selected = food.getAsInt();
        if (stateTicks % 10 == 1) {
            autoEating = true;
            minecraft.options.keyUse.setDown(true);
            minecraft.gameMode.useItem(player, InteractionHand.MAIN_HAND);
        }
        return true;
    }

    private void releaseAutoEat(Minecraft minecraft) {
        if (autoEating) {
            minecraft.options.keyUse.setDown(false);
            autoEating = false;
        }
    }

    private void beginMining() {
        activityMessage = "";
        setState(AutomationState.MINING);
        retries = 0;
        noProgressTicks = 0;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            lastProgressPosition = player.blockPosition();
            lastInventoryItems = player.getInventory().items.stream().mapToInt(ItemStack::getCount).sum();
        }
        startMiningCommand();
    }

    private void startMiningCommand() {
        List<ResourceLocation> ores = configuredOres();
        if (ores.isEmpty()) {
            enterError("no valid ore blocks are configured");
            return;
        }
        try {
            baritone.cancel();
            MiningProfile profile = currentProfile();
            int minY = Math.min(profile.minY, profile.maxY);
            int maxY = Math.max(profile.minY, profile.maxY);
            baritone.mine(ores, minY, maxY);
        } catch (BaritoneException failure) {
            enterError(failure.getMessage());
        }
    }

    private void beginDeposit(Minecraft minecraft, LocalPlayer player) {
        if (InventoryManager.countDepositableStacks(player) == 0) {
            enterError("inventory threshold was reached using only protected supplies");
            return;
        }
        if (state == AutomationState.MINING) {
            lastMiningPosition = player.blockPosition();
        }
        Optional<WorldPosition> chest = PositionCodec.decode(profileFor(minecraft.level).chestPosition);
        if (chest.isEmpty() || minecraft.level == null || !chest.get().isIn(minecraft.level)) {
            enterError("chest is not configured in the current dimension");
            return;
        }
        cancelBaritoneForStop();
        activityMessage = Component.translatable("activity.orepilot.depositing").getString();
        storageAnchor = chest.get().blockPos();
        activeChestPosition = null;
        placementTarget = null;
        portableCraftingTable = null;
        rejectedChests.clear();
        setState(AutomationState.DEPOSITING);
        setDepositPhase(DepositPhase.TRAVELING);
        prepareNextStorageDestination(minecraft, player, minecraft.level);
    }

    private void beginResume(Minecraft minecraft) {
        if (lastMiningPosition == null) {
            beginMining();
            return;
        }
        activityMessage = Component.translatable("activity.orepilot.resuming").getString();
        setState(AutomationState.RESUMING);
        navigate(lastMiningPosition, 2);
    }

    private void beginCraftChest(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        if (!OrePilotConfig.AUTO_CRAFT_CHEST.get()) {
            enterError("no chest exists and automatic chest crafting is disabled");
            return;
        }
        if (InventoryManager.countPlanks(player) < 8) {
            enterError("no chest exists and fewer than eight planks are available");
            return;
        }
        Optional<WorldPosition> table = PositionCodec.decode(profileFor(level).craftingPosition);
        if (table.isEmpty() || !table.get().isIn(level)) {
            enterError("automatic chest crafting needs /orepilot setcrafting in this dimension");
            return;
        }
        craftPurpose = CraftPurpose.CHEST;
        setState(AutomationState.CRAFTING);
        setCraftPhase(CraftPhase.TRAVELING);
        navigate(table.get().blockPos(), 3);
    }

    private Optional<? extends Recipe<?>> findSupplyRecipe(ClientLevel level, LocalPlayer player, SupplyKind kind) {
        return level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
                .filter(recipe -> {
                    ItemStack result = recipe.getResultItem(level.registryAccess());
                    return isSupplyRecipeResult(result, kind);
                })
                .filter(recipe -> hasRecipeMaterials(player, recipe))
                .max(Comparator.comparingInt(recipe -> supplyRecipeScore(
                        recipe.getResultItem(level.registryAccess()), kind
                )));
    }

    private Optional<? extends Recipe<?>> findPortableRecipe(ClientLevel level, LocalPlayer player,
                                                             CraftPurpose purpose) {
        return level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
                .filter(recipe -> isPortableRecipeResult(
                        recipe.getResultItem(level.registryAccess()), purpose
                ))
                .filter(recipe -> hasRecipeMaterials(player, recipe))
                .findFirst();
    }

    private Optional<? extends Recipe<?>> findPortableRecipeCandidate(ClientLevel level, CraftPurpose purpose) {
        return level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
                .filter(recipe -> isPortableRecipeResult(
                        recipe.getResultItem(level.registryAccess()), purpose
                ))
                .findFirst();
    }

    private boolean isPortableRecipeResult(ItemStack result, CraftPurpose purpose) {
        return switch (purpose) {
            case PLANKS -> result.is(net.minecraft.tags.ItemTags.PLANKS);
            case STICKS -> result.is(Items.STICK);
            case CRAFTING_TABLE -> result.is(Items.CRAFTING_TABLE);
            default -> false;
        };
    }

    private boolean portableCraftingComplete(LocalPlayer player, CraftPurpose purpose) {
        return switch (purpose) {
            case PLANKS -> InventoryManager.countPlanks(player) > 0;
            case STICKS -> InventoryManager.countItem(player, Items.STICK) >= 2;
            case CRAFTING_TABLE -> InventoryManager.countItem(player, Items.CRAFTING_TABLE) > 0;
            default -> false;
        };
    }

    private String portableCraftingMessage(ClientLevel level, CraftPurpose purpose) {
        if (findPortableRecipeCandidate(level, purpose).isEmpty()) {
            return Component.translatable("error.orepilot.portable_recipe_missing").getString();
        }
        return switch (purpose) {
            case PLANKS -> Component.translatable("error.orepilot.portable_planks_needed").getString();
            case STICKS -> Component.translatable("error.orepilot.portable_sticks_needed").getString();
            case CRAFTING_TABLE -> Component.translatable("error.orepilot.portable_table_needed").getString();
            default -> Component.translatable("error.orepilot.portable_recipe_missing").getString();
        };
    }

    private static boolean isPortableSetupPurpose(CraftPurpose purpose) {
        return purpose == CraftPurpose.PLANKS
                || purpose == CraftPurpose.STICKS
                || purpose == CraftPurpose.CRAFTING_TABLE;
    }

    private static boolean hasRecipeMaterials(LocalPlayer player, Recipe<?> recipe) {
        return InventoryManager.hasRecipeMaterials(player, recipe.getIngredients());
    }

    private static int supplyRecipeScore(ItemStack result, SupplyKind kind) {
        if (kind == SupplyKind.FOOD) {
            var food = result.getFoodProperties(null);
            return food == null ? 0 : food.getNutrition() * 100 + result.getCount();
        }
        if (kind == SupplyKind.CUSTOM) {
            return 1;
        }
        String path = String.valueOf(ForgeRegistries.ITEMS.getKey(result.getItem()));
        if (path.contains("netherite")) {
            return 5;
        }
        if (path.contains("diamond")) {
            return 4;
        }
        if (path.contains("iron")) {
            return 3;
        }
        if (path.contains("gold")) {
            return 2;
        }
        if (path.contains("stone")) {
            return 1;
        }
        return 0;
    }

    private String missingSupplyMessage(ClientLevel level, LocalPlayer player, SupplyKind kind) {
        Optional<? extends Recipe<?>> candidate = findBestSupplyRecipe(level, player, kind);
        if (candidate.isEmpty()) {
            return kind == SupplyKind.PICKAXE
                    ? Component.translatable("error.orepilot.no_pickaxe_recipe").getString()
                    : kind == SupplyKind.FOOD
                    ? Component.translatable("error.orepilot.no_food_recipe").getString()
                    : Component.translatable("error.orepilot.no_custom_recipe",
                    localItemName(customSupplyItem)).getString();
        }
        List<String> missing = new ArrayList<>();
        for (Ingredient ingredient : candidate.get().getIngredients()) {
            if (ingredient.isEmpty() || player.getInventory().items.stream()
                    .anyMatch(stack -> !stack.isEmpty() && ingredient.test(stack))) {
                continue;
            }
            ItemStack[] options = ingredient.getItems();
            String label = options.length == 0
                    ? Component.translatable("error.orepilot.unknown_ingredient").getString()
                    : new ItemStack(options[0].getItem()).getHoverName().getString();
            if (!missing.contains(label)) {
                missing.add(label);
            }
        }
        if (missing.isEmpty()) {
            return Component.translatable("error.orepilot.recipe_grid_failed").getString();
        }
        return Component.translatable("error.orepilot.missing_materials",
                String.join("、", missing)).getString();
    }

    private static String localItemName(ResourceLocation itemId) {
        if (itemId == null) {
            return Component.translatable("error.orepilot.unknown_item").getString();
        }
        net.minecraft.world.item.Item item = ForgeRegistries.ITEMS.getValue(itemId);
        return item == null
                ? itemId.toString()
                : new ItemStack(item).getHoverName().getString();
    }

    private Optional<? extends Recipe<?>> findBestSupplyRecipe(ClientLevel level, LocalPlayer player,
                                                               SupplyKind kind) {
        return level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
                .filter(recipe -> {
                    ItemStack result = recipe.getResultItem(level.registryAccess());
                    return isSupplyRecipeResult(result, kind);
                })
                .max(Comparator.comparingInt(recipe -> supplyRecipeScore(
                        recipe.getResultItem(level.registryAccess()), kind
                ) - missingIngredientCount(player, recipe) * 100));
    }

    private boolean isSupplyRecipeResult(ItemStack result, SupplyKind kind) {
        return switch (kind) {
            case PICKAXE -> result.getItem() instanceof net.minecraft.world.item.PickaxeItem;
            case FOOD -> result.isEdible();
            case CUSTOM -> customSupplyItem != null
                    && ForgeRegistries.ITEMS.getValue(customSupplyItem) != null
                    && result.is(ForgeRegistries.ITEMS.getValue(customSupplyItem));
        };
    }

    private static int missingIngredientCount(LocalPlayer player, Recipe<?> recipe) {
        return (int) recipe.getIngredients().stream()
                .filter(ingredient -> !ingredient.isEmpty())
                .filter(ingredient -> player.getInventory().items.stream()
                        .noneMatch(stack -> !stack.isEmpty() && ingredient.test(stack)))
                .count();
    }

    private void enterRetreat(Minecraft minecraft, String reason) {
        if (minecraft.player != null && state == AutomationState.MINING) {
            lastMiningPosition = minecraft.player.blockPosition();
        }
        Optional<WorldPosition> home = PositionCodec.decode(profileFor(minecraft.level).homePosition);
        if (home.isEmpty() || minecraft.level == null || !home.get().isIn(minecraft.level)) {
            enterError("cannot retreat safely because home is not configured in this dimension");
            return;
        }
        cancelBaritoneForStop();
        closeOpenContainer(minecraft.player);
        OrePilot.LOGGER.warn("OrePilot retreat triggered: {}", reason);
        combatTarget = null;
        safeTicks = 0;
        setState(AutomationState.RETREATING);
        navigate(home.get().blockPos(), 3);
    }

    private void continueAfterSafety(Minecraft minecraft, LocalPlayer player) {
        combatTarget = null;
        safeTicks = 0;
        if (inventoryNeedsDeposit(player)) {
            beginDeposit(minecraft, player);
        } else {
            beginResume(minecraft);
        }
    }

    private void prepareNextStorageDestination(Minecraft minecraft, LocalPlayer player, ClientLevel level) {
        if (storageAnchor == null) {
            enterError("storage anchor is not configured");
            return;
        }
        Optional<BlockPos> availableChest = storageProvider.findAvailableStorage(
                level, player, storageAnchor, rejectedChests
        );
        if (availableChest.isPresent()) {
            activeChestPosition = availableChest.get();
            placementTarget = null;
            setDepositPhase(DepositPhase.TRAVELING);
            navigate(activeChestPosition, 1);
            return;
        }

        activeChestPosition = null;
        placementTarget = OrePilotConfig.AUTO_PLACE_CHEST.get()
                ? storageProvider.findPlacement(level, storageAnchor).orElse(null)
                : null;
        if (placementTarget != null && InventoryManager.countItem(player, Items.CHEST) > 0) {
            setDepositPhase(DepositPhase.TRAVELING);
            navigate(placementTarget, 1);
            return;
        }
        if (placementTarget == null && !OrePilotConfig.AUTO_PLACE_CHEST.get()) {
            enterError("all nearby chests are full and automatic chest placement is disabled");
            return;
        }
        if (placementTarget == null) {
            enterError("all nearby storage is full and no safe chest placement position was found");
            return;
        }
        beginCraftChest(minecraft, player, level);
    }

    private void rejectChestAndAdjacent(ClientLevel level, BlockPos chestPosition) {
        rejectedChests.add(chestPosition);
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos adjacent = chestPosition.relative(direction);
            if (StorageManager.isStorageBlock(level, adjacent)) {
                rejectedChests.add(adjacent);
            }
        }
    }

    private void navigate(BlockPos destination, int radius) {
        try {
            baritone.navigateNear(destination, radius);
        } catch (BaritoneException failure) {
            enterError(failure.getMessage());
        }
    }

    private void tickNavigation(BlockPos destination, int radius) {
        if (stateTicks > OrePilotConfig.PATH_TIMEOUT_SECONDS.get() * 20) {
            enterError("navigation timed out while in state " + state);
            return;
        }
        if (stateTicks % 100 != 0) {
            return;
        }
        try {
            if (!baritone.isPathing()) {
                retries++;
                if (retries > OrePilotConfig.MAX_RETRIES.get()) {
                    enterError("Baritone stopped before reaching the destination");
                } else {
                    baritone.navigateNear(destination, radius);
                }
            }
        } catch (BaritoneException failure) {
            enterError(failure.getMessage());
        }
    }

    private boolean inventoryNeedsDeposit(LocalPlayer player) {
        return InventoryManager.occupiedRatio(player) >= OrePilotConfig.INVENTORY_FULL_THRESHOLD.get();
    }

    private List<ResourceLocation> configuredOres() {
        MiningProfile profile = currentProfile();
        List<ResourceLocation> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String configured : profile.oreTargets) {
            if (configured == null || configured.isBlank()) {
                continue;
            }
            if (configured.startsWith("#")) {
                Optional<ResourceLocation> tagId = parseResourceLocation(configured.substring(1));
                if (tagId.isEmpty()) {
                    OrePilot.LOGGER.error("Ignoring invalid block tag target: {}", configured);
                    continue;
                }
                TagKey<Block> tag = TagKey.create(Registries.BLOCK, tagId.get());
                ForgeRegistries.BLOCKS.tags().getTag(tag).stream()
                        .map(ForgeRegistries.BLOCKS::getKey)
                        .filter(java.util.Objects::nonNull)
                        .filter(id -> !isBlacklisted(profile, id))
                        .filter(id -> !FORBIDDEN_ORES.contains(id.toString()))
                        .map(ResourceLocation::toString)
                        .filter(seen::add)
                        .map(id -> parseResourceLocation(id).orElseThrow())
                        .forEach(result::add);
                continue;
            }
            Optional<ResourceLocation> parsed = parseResourceLocation(configured);
            if (parsed.isEmpty() || FORBIDDEN_ORES.contains(parsed.get().toString())
                    || !ForgeRegistries.BLOCKS.containsKey(parsed.get())
                    || isBlacklisted(profile, parsed.get())) {
                OrePilot.LOGGER.error("Ignoring invalid or forbidden ore target: {}", configured);
                continue;
            }
            if (seen.add(parsed.get().toString())) {
                result.add(parsed.get());
            }
        }
        return result;
    }

    private boolean isBlacklisted(MiningProfile profile, ResourceLocation id) {
        Block block = ForgeRegistries.BLOCKS.getValue(id);
        if (block == null) {
            return true;
        }
        for (String configured : profile.oreBlacklist) {
            if (configured.equals(id.toString())) {
                return true;
            }
            if (configured.startsWith("#")) {
                Optional<ResourceLocation> tagId = parseResourceLocation(configured.substring(1));
                if (tagId.isPresent() && ForgeRegistries.BLOCKS.tags()
                        .getTag(TagKey.create(Registries.BLOCK, tagId.get())).contains(block)) {
                    return true;
                }
            }
        }
        return false;
    }

    private Optional<String> validateExecutionPolicy(Minecraft minecraft) {
        if (minecraft.hasSingleplayerServer()) {
            return Optional.empty();
        }
        ExecutionPolicy policy = OrePilotConfig.EXECUTION_POLICY.get();
        if (policy == ExecutionPolicy.SINGLEPLAYER_ONLY) {
            return Optional.of("executionPolicy is SINGLEPLAYER_ONLY");
        }
        if (minecraft.getCurrentServer() == null) {
            return Optional.of("current server address is unavailable");
        }
        if (policy == ExecutionPolicy.ANY_SERVER) {
            return Optional.empty();
        }
        String current = minecraft.getCurrentServer().ip.toLowerCase(Locale.ROOT);
        String hostWithoutPort = current.replaceFirst(":\\d+$", "");
        boolean allowed = OrePilotConfig.ALLOWED_SERVERS.get().stream()
                .map(value -> value.toLowerCase(Locale.ROOT))
                .anyMatch(value -> value.equals(current) || value.equals(hostWithoutPort));
        return allowed ? Optional.empty() : Optional.of("server " + current + " is not in allowedServers");
    }

    private void autoDetectNearbyStations(ClientLevel level, BlockPos home, MiningProfile profile) {
        int radius = OrePilotConfig.STORAGE_SCAN_RADIUS.get();
        Optional<BlockPos> chest = storageProvider.findNearestStorage(level, home, radius);
        Optional<BlockPos> craftingTable = StorageManager.findNearestCraftingTable(level, home, radius);
        if (chest.isEmpty() && craftingTable.isEmpty()) {
            notifyPlayer(Component.translatable("message.orepilot.auto_detect_none", radius));
            return;
        }
        chest.map(position -> PositionCodec.encode(level, position))
                .ifPresent(position -> profile.chestPosition = position);
        craftingTable.map(position -> PositionCodec.encode(level, position))
                .ifPresent(position -> profile.craftingPosition = position);
        MiningProfileStore.save();
        notifyPlayer(Component.translatable(
                "message.orepilot.auto_detected_stations",
                chest.map(BlockPos::toShortString).orElse("-"),
                craftingTable.map(BlockPos::toShortString).orElse("-")
        ));
    }

    private static Optional<BlockPos> targetedBlock(Minecraft minecraft, double maximumDistance) {
        if (minecraft.player == null || minecraft.hitResult == null
                || minecraft.hitResult.getType() != HitResult.Type.BLOCK) {
            return Optional.empty();
        }
        BlockPos position = ((BlockHitResult) minecraft.hitResult).getBlockPos();
        return minecraft.player.distanceToSqr(Vec3.atCenterOf(position)) <= maximumDistance * maximumDistance
                ? Optional.of(position) : Optional.empty();
    }

    private static Optional<BlockHitResult> placementHit(ClientLevel level, BlockPos target) {
        if (!level.getBlockState(target).canBeReplaced()) {
            return Optional.empty();
        }
        for (Direction face : Direction.values()) {
            BlockPos support = target.relative(face.getOpposite());
            if (level.getBlockState(support).isFaceSturdy(level, support, face)) {
                return Optional.of(new BlockHitResult(Vec3.atCenterOf(support), face, support, false));
            }
        }
        return Optional.empty();
    }

    private static Optional<BlockPos> findPortablePlacement(ClientLevel level, LocalPlayer player) {
        BlockPos origin = player.blockPosition();
        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos candidate : BlockPos.betweenClosed(
                origin.offset(-2, -1, -2),
                origin.offset(2, 1, 2)
        )) {
            BlockPos immutable = candidate.immutable();
            if (level.hasChunkAt(immutable)
                    && level.getBlockState(immutable).getFluidState().isEmpty()
                    && placementHit(level, immutable).isPresent()) {
                candidates.add(immutable);
            }
        }
        candidates.sort(Comparator.comparingDouble(position -> position.distSqr(origin)));
        return candidates.stream().findFirst();
    }

    private static Optional<ResourceLocation> parseResourceLocation(String value) {
        if (value == null) {
            return Optional.empty();
        }
        String[] parts = value.toLowerCase(Locale.ROOT).split(":", -1);
        if (parts.length != 2) {
            return Optional.empty();
        }
        try {
            return Optional.of(new ResourceLocation(parts[0], parts[1]));
        } catch (ResourceLocationException invalid) {
            return Optional.empty();
        }
    }

    private static Optional<String> normalizeTarget(String value, boolean requireExistingBlock) {
        if (value == null) {
            return Optional.empty();
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        boolean tag = normalized.startsWith("#");
        String idText = tag ? normalized.substring(1) : normalized;
        Optional<ResourceLocation> id = parseResourceLocation(idText);
        if (id.isEmpty()) {
            return Optional.empty();
        }
        if (!tag && (FORBIDDEN_ORES.contains(id.get().toString())
                || (requireExistingBlock && !ForgeRegistries.BLOCKS.containsKey(id.get())))) {
            return Optional.empty();
        }
        return Optional.of(tag ? "#" + id.get() : id.get().toString());
    }

    private static Optional<String> normalizeItem(String value) {
        Optional<ResourceLocation> id = parseResourceLocation(value == null
                ? "" : value.trim().toLowerCase(Locale.ROOT));
        if (id.isEmpty() || !ForgeRegistries.ITEMS.containsKey(id.get())) {
            return Optional.empty();
        }
        return Optional.of(id.get().toString());
    }

    private static Optional<ResourceLocation> targetedBlockId(Minecraft minecraft) {
        return targetedBlock(minecraft, 8.0D)
                .map(position -> ForgeRegistries.BLOCKS.getKey(minecraft.level.getBlockState(position).getBlock()))
                .filter(java.util.Objects::nonNull);
    }

    private static boolean isNear(LocalPlayer player, BlockPos position, int radius) {
        return player.distanceToSqr(Vec3.atCenterOf(position)) <= radius * radius;
    }

    private static boolean isWithinResumeRange(LocalPlayer player, BlockPos position, int horizontalRadius) {
        BlockPos current = player.blockPosition();
        return Math.abs(current.getX() - position.getX()) <= horizontalRadius
                && Math.abs(current.getZ() - position.getZ()) <= horizontalRadius
                && Math.abs(current.getY() - position.getY()) <= 1;
    }

    private void setState(AutomationState newState) {
        AutomationState previous = state;
        state = newState;
        stateTicks = 0;
        phaseTicks = 0;
        retries = 0;
        OrePilot.LOGGER.info("OrePilot state: {} -> {}", previous, newState);
        notifyPlayer(Component.translatable("message.orepilot.state_changed", stateComponent(newState)));
    }

    private void setDepositPhase(DepositPhase phase) {
        depositPhase = phase;
        phaseTicks = 0;
    }

    private void setCraftPhase(CraftPhase phase) {
        craftPhase = phase;
        phaseTicks = 0;
    }

    private void completeTask() {
        cancelBaritoneForStop();
        releaseAutoEat(Minecraft.getInstance());
        closeOpenContainer(Minecraft.getInstance().player);
        state = AutomationState.IDLE;
        stateTicks = 0;
        lastError = "";
        activityMessage = "";
        notifyPlayer(Component.translatable("message.orepilot.task_complete"));
    }

    private void pauseWithReason(String reason) {
        cancelBaritoneForStop();
        releaseAutoEat(Minecraft.getInstance());
        closeOpenContainer(Minecraft.getInstance().player);
        lastError = reason == null ? "paused" : reason;
        activityMessage = "";
        state = AutomationState.PAUSED;
        stateTicks = 0;
        phaseTicks = 0;
        notifyPlayer(Component.translatable("message.orepilot.paused_reason", lastError));
    }

    private void enterError(String message) {
        cancelBaritoneForStop();
        Minecraft minecraft = Minecraft.getInstance();
        releaseAutoEat(minecraft);
        closeOpenContainer(minecraft.player);
        lastError = message == null ? "unknown error" : message;
        activityMessage = "";
        state = AutomationState.ERROR;
        stateTicks = 0;
        OrePilot.LOGGER.error("OrePilot entered ERROR: {}", lastError);
        notifyPlayer(Component.translatable("message.orepilot.error", lastError));
    }

    private void cancelBaritoneForStop() {
        try {
            baritone.cancel();
        } catch (BaritoneException cancellationFailure) {
            OrePilot.LOGGER.error("Baritone cancellation failed during a safe stop", cancellationFailure);
        }
    }

    private void resetForDisconnectedWorld() {
        cancelBaritoneForStop();
        releaseAutoEat(Minecraft.getInstance());
        state = AutomationState.IDLE;
        combatTarget = null;
        storageAnchor = null;
        activeChestPosition = null;
        placementTarget = null;
        rejectedChests.clear();
        stateTicks = 0;
    }

    private static void closeOpenContainer(LocalPlayer player) {
        if (player != null && player.containerMenu != player.inventoryMenu) {
            player.closeContainer();
        }
    }

    private boolean isRunning() {
        return state != AutomationState.IDLE && state != AutomationState.PAUSED && state != AutomationState.ERROR;
    }

    private static Component stateComponent(AutomationState state) {
        return Component.translatable("state.orepilot." + state.name().toLowerCase(Locale.ROOT));
    }

    private static void notifyPlayer(Component component) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            player.sendSystemMessage(Component.translatable("message.orepilot.prefix").append(component));
        }
    }

    private AutomationController() {
    }

    private enum DepositPhase {
        TRAVELING,
        OPENING,
        TRANSFERRING,
        PLACING
    }

    private enum CraftPhase {
        TRAVELING,
        OPENING,
        REQUESTING_RECIPE,
        TAKING_RESULT,
        PLACING_TABLE
    }

    private enum SupplyPhase {
        TRAVELING,
        CHECKING
    }

    private enum SupplyKind {
        PICKAXE,
        FOOD,
        CUSTOM
    }

    private enum CraftPurpose {
        CHEST,
        PICKAXE,
        FOOD,
        CUSTOM,
        PLANKS,
        STICKS,
        CRAFTING_TABLE
    }
}

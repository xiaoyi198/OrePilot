package com.example.orepilot.client;

import static com.example.orepilot.client.AutomationState.*;
import static com.example.orepilot.client.RunPlan.Mode;

import com.example.orepilot.OrePilot;
import com.example.orepilot.config.CombatStrategy;
import com.example.orepilot.config.MiningProfileStore;
import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

/** Owns every transient resource for a single run. No navigation survives close(). */
final class MiningSession implements AutoCloseable {
    record Bookmark(
            String world,
            String dimension,
            String name,
            BlockPos mine,
            int elapsed,
            int durationStart,
            Mode mode,
            boolean finishing,
            boolean deposit,
            int mined,
            int moved,
            MaterialOrder order,
            FieldTask field,
            RunLog log,
            IronBatch pending) {
        boolean matches(String world, RunPlan plan) {
            return this.world.equals(world)
                    && dimension.equals(plan.profile().dimension)
                    && name.equals(plan.profile().name)
                    && mode == plan.mode();
        }
    }

    private final Minecraft mc;
    private final String world;
    private int revision = MiningProfileStore.revision();
    private final RunPlan plan;
    private final java.util.Set<String> futureSupplies;
    private final StallMonitor monitor = new StallMonitor();
    private final com.example.orepilot.config.MiningProfile stockProfile;
    private final BaritoneBridge driver;
    private final Travel travel;
    private final RunLog log;
    private final StationAccess station;
    private MiningJob mining;
    private String material;
    private LocalHarvest local;
    private int sinceYield, bestShortfall = Integer.MAX_VALUE;
    private int durationStart;
    private FieldRunner field;
    private int previousMined;
    private final Survival survival;
    private final HazardWatch hazard;
    private boolean evacuated;
    private int lastSwim = -2400;
    private BlockPos mine;
    private Warehouse warehouse;
    private DepotTask depotTask;
    private Stocktake audit;
    private boolean directReturn, expired;
    private Supplies supplies;
    private boolean finishing, depositRequested;
    private int entered, elapsed, safe, moved, retreats, lastRetreat = -2400;
    private int nextInventory, encounterStarted;
    private int supplyRounds;
    private AutomationState state = RESUMING;
    private Component detail = Component.empty();

    MiningSession(Minecraft mc, String world, RunPlan plan, Bookmark previous) {
        this.mc = mc;
        this.world = world;
        this.plan = plan;
        futureSupplies = AutomationController.INSTANCE.queue.futureSupplies();
        stockProfile = plan.profile().copy(plan.profile().name);
        if (plan.gathering()
                && plan.targets().stream()
                        .noneMatch(
                                b ->
                                        b.defaultBlockState().requiresCorrectToolForDrops()
                                                || b.defaultBlockState()
                                                        .is(
                                                                net.minecraft.tags.BlockTags
                                                                        .MINEABLE_WITH_PICKAXE)))
            stockProfile.autoResupplyTools = false;
        if (plan.field() != null) {
            stockProfile.autoResupplyTools =
                    plan.profile().autoResupplyTools
                            && plan.field().spec.kind() == FieldSpec.Kind.TUNNEL;
            mine = OreSurvey.pos(plan.field().spec.origin());
        } else mine = mc.player.blockPosition();
        if (plan.order() != null && plan.order().origin == null)
            plan.order().origin = OreSurvey.point(mine);
        var protectedBlocks = Targets.expand(plan.profile().oreBlacklist);
        protectedBlocks.addAll(plan.targets());
        driver = new BaritoneBridge(protectedBlocks);
        travel = new Travel(driver);
        travel.strictTravel = plan.field() != null;
        log = previous == null ? new RunLog() : previous.log();
        log.observe(mc.player.getHealth());
        station = new StationAccess(mc, travel, log);
        mining = new MiningJob(mc, travel, plan.profile(), plan.targets(), plan.home());
        survival = new Survival(mc, travel, plan.order());
        hazard = new HazardWatch(mc, travel, plan.home());
        if (previous != null && previous.matches(world, plan)) {
            station.pending = previous.pending();
            mine = previous.mine();
            elapsed = previous.elapsed();
            durationStart = previous.durationStart();
            finishing = previous.finishing();
            if (plan.gathering()
                    && plan.minutes() > 0
                    && elapsed - durationStart >= plan.minutes() * 1200) {
                durationStart = elapsed;
                if (plan.order() != null || plan.field() != null) finishing = false;
            }
            depositRequested = previous.deposit();
            mining.mined = previous.mined();
            moved = previous.moved();
        }
        if (plan.mode() == Mode.DEPOSIT || plan.mode() == Mode.HOME) finishing = true;
        if (previous != null && plan.mode() == Mode.AUDIT) finishing = false;
    }

    boolean ownsMenu() {
        return station.occupied() && !station.foreignMenu();
    }

    Mode mode() {
        return plan.mode();
    }

    AutomationState state() {
        return state;
    }

    Component detail() {
        return detail;
    }

    int mined() {
        return depotTask != null
                ? depotTask.progress()
                : plan.field() == null
                        ? previousMined + mining.mined + (local == null ? 0 : local.count())
                        : plan.field().progress;
    }

    private boolean working() {
        return state == MINING || state == WORKING;
    }

    private AutomationState workingState() {
        return plan.field() == null ? MINING : WORKING;
    }

    int moved() {
        if (plan.request() != null && plan.request().action == DepotTask.Action.PUT)
            return log.cargo.values().stream().mapToInt(n -> n).sum();
        return plan.field() != null && plan.field().hauling()
                ? plan.field().progress
                : moved + (warehouse == null ? 0 : warehouse.moved);
    }

    int elapsed() {
        return elapsed;
    }

    Bookmark bookmark() {
        BlockPos pos = working() && mc.player != null ? mc.player.blockPosition() : mine;
        return new Bookmark(
                world,
                plan.profile().dimension,
                plan.profile().name,
                pos,
                elapsed,
                durationStart,
                plan.mode(),
                finishing,
                depositRequested || warehouse != null,
                mined(),
                moved(),
                plan.order(),
                plan.field(),
                log,
                station.pending);
    }

    Stocktake audit() {
        return directReturn ? null : audit;
    }

    void requestHome() {
        directReturn = true;
        interruptWork();
        finishing = true;
        depositRequested = false;
        enter(RETURNING);
    }

    void requestDeposit() {
        depositRequested = true;
    }

    private void enter(AutomationState newState) {
        if (state == newState) return;
        if (state == COMBAT || state == RETREATING)
            OrePilot.LOGGER.info(
                    "Defense summary: {} swings, {} shots, {} guards, {} hp",
                    survival.guard.swings,
                    survival.guard.shots,
                    survival.guard.blocks,
                    mc.player.getHealth());
        if (state != COMBAT
                && state != RETREATING
                && (newState == COMBAT || newState == RETREATING)) {
            survival.guard.beginEncounter();
            encounterStarted = travel.clock;
        }
        if (working()) mine = mc.player.blockPosition();
        if (depotTask != null) depotTask.release();
        if (field != null) field.interrupt();
        if (local != null) local.interrupt();
        mining.suspend();
        hazard.release();
        survival.release();
        station.close();
        detail = Component.empty();
        OrePilot.LOGGER.info(
                "OrePilot {} -> {} at {} ({} progress, {} stored)",
                state,
                newState,
                mc.player.blockPosition().toShortString(),
                mined(),
                moved());
        state = newState;
        entered = travel.clock;
        safe = 0;
    }

    private void interruptWork() {
        if (depotTask != null) {
            depotTask.release();
            depotTask = null;
        }
        depositRequested |= warehouse != null;
        moved = moved();
        if (warehouse != null) warehouse.release();
        warehouse = null;
        supplies = null;
    }

    private void retreat() {
        if (travel.clock - lastRetreat > 2400) retreats = 0;
        lastRetreat = travel.clock;
        retreats++;
        log.retreats++;
        interruptWork();
        enter(RETREATING);
    }

    private void startSupply() {
        if (++supplyRounds > 8) throw TaskFailure.pause("supply_loop");
        log.stocks++;
        enter(SUPPLYING);
        supplies =
                new Supplies(
                        mc, station, stockProfile, plan.home(), plan.supply(), plan.table(), false);
    }

    private boolean cargo(net.minecraft.world.item.ItemStack stack) {
        if (stack.isEmpty()
                || futureSupplies.contains(RecipeCatalog.id(stack))
                || futureSupplies.contains("#minecraft:saplings")
                        && stack.is(net.minecraft.tags.ItemTags.SAPLINGS)) return false;
        if (plan.field() != null)
            return FieldRunner.cargo(plan.field(), stack, plan.profile(), finishing);
        if (plan.order() != null && !finishing) {
            var item = RecipeCatalog.id(stack);
            if (plan.order().supplies.containsKey(item)
                    || stack.is(net.minecraft.tags.ItemTags.SAPLINGS)
                    || stack.is(net.minecraft.world.item.Items.WHEAT_SEEDS)
                    || stack.is(net.minecraft.world.item.Items.BEETROOT_SEEDS)
                    || stack.is(net.minecraft.world.item.Items.NETHER_WART)
                    || stack.is(net.minecraft.world.item.Items.COCOA_BEANS)
                    || stack.is(net.minecraft.world.item.Items.BONE_MEAL)) return false;
        }
        if (!InventoryManager.isProtected(stack)) return true;
        if (stack.hasTag() || stack.isDamageableItem() || stack.getMaxStackSize() == 1)
            return false;
        String id = RecipeCatalog.id(stack);
        if (plan.profile().customSupplyItems.contains(id)
                || OrePilotConfig.PROTECTED_ITEMS.get().contains(id)) return false;
        if (stack.is(net.minecraft.tags.ItemTags.LOGS)
                && !plan.targets().isEmpty()
                && plan.targets().stream()
                        .allMatch(b -> b.defaultBlockState().is(net.minecraft.tags.BlockTags.LOGS)))
            return true;
        return plan.order() != null && plan.order().required.containsKey(id) && !stack.isEdible();
    }

    private void chooseNext() {
        var p = mc.player;
        if (directReturn) {
            enter(RETURNING);
            return;
        }
        if (evacuated) throw TaskFailure.pause("escape_done", hazard.source());
        if (station.pending != null) {
            startSupply();
            return;
        }
        if (plan.mode() == Mode.WAIT) {
            enter(WAITING);
            return;
        }
        if (plan.mode() == Mode.DEPOT) {
            if (finishing) enter(RETURNING);
            else enter(WAREHOUSING);
            return;
        }
        if (plan.mode() == Mode.AUDIT) {
            if (finishing) enter(RETURNING);
            else {
                audit = new Stocktake();
                enter(AUDITING);
            }
            return;
        }
        int count = InventoryManager.countDepositableStacks(p, this::cargo);
        boolean full =
                InventoryManager.occupiedRatio(p) >= OrePilotConfig.INVENTORY_FULL_THRESHOLD.get()
                        && (count >= 2
                                || p.getInventory().getFreeSlot() < 0
                                || !working() && state != RESUMING);
        if (plan.mode() != Mode.HOME
                && count > 0
                && (depositRequested
                        || full
                        || finishing
                                && (plan.mode() == Mode.DEPOSIT
                                        || plan.profile().registeredChest
                                        || !plan.profile().depotOrigin.isBlank()))) {
            depositRequested = false;
            enter(DEPOSITING);
            log.trips++;
            warehouse = new Warehouse(mc, station, plan, this::cargo);
        } else if (finishing) {
            enter(RETURNING);
        } else if (plan.field() != null && plan.field().hauling()) {
            enter(WORKING);
        } else if (p.getInventory().getFreeSlot() < 0) {
            throw TaskFailure.pause("no_room");
        } else if (Supplies.need(p, stockProfile) != null) {
            startSupply();
        } else if (plan.mode() == Mode.STOCK) {
            enter(RETURNING);
        } else if (p.blockPosition().distSqr(mine) > 4 && !working()) {
            enter(RESUMING);
        } else {
            depositRequested = false;
            enter(workingState());
        }
    }

    private void checkProgress() {
        if (state == WAITING
                || state == COMBAT
                || state == RETREATING
                || state == RESPAWNING
                || station.occupied()) {
            monitor.hold(travel.clock);
            return;
        }
        if (travel.clock % 20 != 0) return;
        long progress = ((long) mined() << 32) + moved();
        if (plan.field() != null) progress = 31 * progress + plan.field().cursor;
        if (warehouse != null) progress = 31 * progress + warehouse.progress();
        int delay = Math.min(800, 20 * OrePilotConfig.PATH_TIMEOUT_SECONDS.get());
        switch (monitor.inspect(
                travel.clock,
                mc.player.blockPosition().asLong(),
                progress,
                delay,
                Math.min(2, OrePilotConfig.MAX_RETRIES.get()))) {
            case OK -> {}
            case REPLAN -> {
                travel.replans++;
                mining.suspend();
                if (field != null) field.interrupt();
                if (local != null) local.interrupt();
                travel.stop();
                ProfileActions.notifyPlayer(Component.translatable("message.orepilot.replan"));
            }
            case STOP ->
                    throw TaskFailure.pause("stall", mc.player.blockPosition().toShortString());
        }
    }

    private void evacuate() {
        log.retreats++;
        interruptWork();
        enter(EVACUATING);
        detail = Component.translatable("activity.orepilot.escape", hazard.source());
        ProfileActions.notifyPlayer(detail);
    }

    boolean tick() {
        if (!plan.profile().dimension.equals(mc.level.dimension().location().toString()))
            throw TaskFailure.pause("world");
        if (revision != MiningProfileStore.revision()) throw TaskFailure.pause("profile_changed");
        if (mc.isPaused()) {
            if (depotTask != null) depotTask.release();
            if (warehouse != null) warehouse.release();
            if (field != null) field.release();
            if (local != null) local.release();
            mining.release();
            hazard.release();
            survival.release();
            return false;
        }
        var p = mc.player;
        travel.clock++;
        log.observe(p.getHealth());
        elapsed++;
        int age = travel.clock - entered;
        if (p.isDeadOrDying() || mc.screen instanceof DeathScreen) {
            if (state != RESPAWNING) log.deaths++;
            if (!OrePilotConfig.AUTO_REVIVE.get() || mc.level.getLevelData().isHardcore())
                throw TaskFailure.pause("died");
            if (state != RESPAWNING) {
                interruptWork();
                enter(RESPAWNING);
            } else if (age > 200) throw TaskFailure.pause("died");
            else if (age == 25) p.respawn();
            return false;
        }
        if (state == RESPAWNING) {
            retreat();
            return false;
        }
        if (station.foreignMenu()) throw TaskFailure.pause("menu_changed");
        if (mc.screen != null && !station.occupied()) {
            if (mc.screen instanceof OrePilotDashboardScreen) {
                if (field != null) field.interrupt();
                if (local != null) local.interrupt();
                mining.suspend();
                hazard.release();
                survival.release();
                return false;
            }
            throw TaskFailure.pause("menu_changed");
        }
        var policy = OrePilotConfig.COMBAT_STRATEGY.get();
        if (state != EVACUATING && hazard.check(false)) {
            evacuate();
            return false;
        }
        if (state == EVACUATING) {
            monitor.hold(travel.clock);
            if (!hazard.escape()) return false;
            evacuated = true;
            if (survival.threat() != null && policy != CombatStrategy.IGNORE)
                enter(policy == CombatStrategy.COMBAT ? COMBAT : RETREATING);
            else if (p.getHealth() <= OrePilotConfig.MINIMUM_HEALTH.get()) retreat();
            else throw TaskFailure.pause("escape_done", hazard.source());
            return false;
        }
        if (state != SURFACING && hazard.shortOfAir()) {
            interruptWork();
            enter(SURFACING);
            log.retreats++;
            hazard.beginSwim();
        }
        if (state == SURFACING) {
            monitor.hold(travel.clock);
            detail =
                    Component.translatable(
                            "activity.orepilot.air", Math.max(0, p.getAirSupply()) / 20);
            if (hazard.breathe()) {
                mine = p.blockPosition();
                if (travel.clock - lastSwim < 1200) throw TaskFailure.pause("swim_repeat");
                lastSwim = travel.clock;
                if (p.getHealth() <= OrePilotConfig.MINIMUM_HEALTH.get()) retreat();
                else chooseNext();
            }
            return false;
        }
        boolean low =
                p.getHealth() <= OrePilotConfig.MINIMUM_HEALTH.get()
                        || p.isOnFire()
                        || p.getAirSupply() < 60;
        if (policy == CombatStrategy.COMBAT
                && !station.occupied()
                && !low
                && mc.screen == null
                && survival.guard.prepare()) return false;
        boolean refuelling =
                (state == SUPPLYING || state == CRAFTING)
                        && p.blockPosition().distSqr(plan.home()) <= 25
                        && survival.threat() == null
                        && !p.isOnFire()
                        && p.getAirSupply() >= 100;
        if (state != RETREATING && low && !refuelling) {
            retreat();
            return false;
        }
        if (state != RETREATING
                && state != COMBAT
                && policy != CombatStrategy.IGNORE
                && (survival.threat() != null
                        || policy == CombatStrategy.COMBAT && survival.guard.projectileDanger())) {
            interruptWork();
            if (policy == CombatStrategy.COMBAT) enter(COMBAT);
            else retreat();
            return false;
        }
        if (state == COMBAT) {
            monitor.hold(travel.clock);
            var mob = survival.threat();
            if (mob == null) {
                if (survival.guard.coverIncoming()) {
                    safe = 0;
                    detail = survival.guard.detail;
                    return false;
                }
                if (safe++ == 0) survival.release();
                if (safe >= 24) chooseNext();
            } else {
                safe = 0;
                if (travel.clock - encounterStarted
                                > OrePilotConfig.COMBAT_TIMEOUT_SECONDS.get() * 20
                        || !survival.defend(mob, plan.home(), false, false)) retreat();
                else detail = survival.guard.detail;
            }
            return false;
        }
        if (state == RETREATING) {
            monitor.hold(travel.clock);
            if (age > OrePilotConfig.PATH_TIMEOUT_SECONDS.get() * 20)
                throw TaskFailure.pause("unsafe");
            var mob = survival.threat();
            if (mob != null) {
                safe = 0;
                if (!low
                        && policy == CombatStrategy.COMBAT
                        && travel.clock - encounterStarted
                                < OrePilotConfig.COMBAT_TIMEOUT_SECONDS.get() * 20
                        && retreats <= OrePilotConfig.MAX_RETRIES.get()
                        && p.getHealth()
                                >= Math.min(
                                        p.getMaxHealth(), OrePilotConfig.MINIMUM_HEALTH.get() + 4)
                        && (age >= 30 && survival.guard.reengage(mob)
                                || survival.guard.counter(mob, age))) {
                    enter(COMBAT);
                    return false;
                }
                if (survival.defend(mob, plan.home(), true, low)) {
                    detail = survival.guard.detail;
                    return false;
                }
            }
            if (mob == null && policy == CombatStrategy.COMBAT && survival.guard.coverIncoming()) {
                detail = survival.guard.detail;
                return false;
            }
            survival.guard.release();
        }
        checkProgress();
        if (policy == CombatStrategy.COMBAT
                && !station.occupied()
                && state != RETREATING
                && !low
                && mc.screen == null
                && (plan.field() == null || !plan.field().hauling())
                && survival.guard.equipArmor()) return false;
        if (!station.occupied()
                && survival.eat(state == RETREATING || p.getHealth() <= p.getMaxHealth() - 4)) {
            if (field != null) field.release();
            if (local != null) local.release();
            mining.release();
            return false;
        }
        boolean hungry =
                OrePilotConfig.AUTO_EAT.get()
                        && p.getFoodData().getFoodLevel() <= (low ? 17 : 6)
                        && !survival.hasFood();
        if (hungry
                && state != RETREATING
                && state != CRAFTING
                && state != SUPPLYING
                && !finishing) {
            retreat();
            return false;
        }
        if (state == RETREATING) {
            if (travel.walk(p, plan.home(), 2)) {
                if (hungry && survival.threat() == null) {
                    if (!stockProfile.autoResupplyFood) throw TaskFailure.pause("hungry");
                    startSupply();
                    supplies.special =
                            new Supplies.Need(
                                    survival::ration,
                                    Component.translatable("supply.orepilot.food"),
                                    false);
                    return false;
                }
                if (retreats > OrePilotConfig.MAX_RETRIES.get()) throw TaskFailure.pause("unsafe");
                if (!low
                        && survival.threat() == null
                        && p.getHealth()
                                >= Math.min(
                                        p.getMaxHealth(), OrePilotConfig.MINIMUM_HEALTH.get() + 2))
                    safe++;
                else safe = 0;
                if (safe >= 40) chooseNext();
            }
            return false;
        }
        if (plan.gathering()
                && !finishing
                && plan.minutes() > 0
                && elapsed - durationStart >= plan.minutes() * 1200) {
            finishing = expired = true;
            if (working() || state == RESUMING) chooseNext();
        }
        switch (state) {
            case WAITING -> {
                long seconds = (plan.waitUntil() - System.currentTimeMillis() + 999) / 1000;
                detail =
                        Component.translatable(
                                "queue.orepilot.waiting",
                                JobTiming.display(plan.waitUntil()),
                                Math.max(0, seconds));
                return seconds <= 0;
            }
            case RESUMING -> {
                chooseNext();
                if (state == RESUMING && travel.reach(p, mine, 2, false)) enter(workingState());
            }
            case MINING, WORKING -> {
                if (age >= 100) supplyRounds = 0;
                if (travel.clock >= nextInventory || depositRequested) {
                    mine = p.blockPosition();
                    nextInventory = travel.clock + 10;
                    chooseNext();
                    if (!working()) return false;
                }
                if (state == WORKING) {
                    if (field == null) field = new FieldRunner(mc, travel, station, plan);
                    try {
                        if (field.tick()) {
                            finishing = true;
                            chooseNext();
                        } else detail = field.detail();
                    } catch (TaskFailure failure) {
                        if (!failure.key.equals("field_unsafe") || !hazard.check(true))
                            throw failure;
                        evacuate();
                    }
                } else {
                    try {
                        if (plan.order() != null) {
                            if (orderTick()) {
                                finishing = true;
                                chooseNext();
                            }
                        } else if (mining.tick()) {
                            finishing = true;
                            chooseNext();
                        } else detail = mining.detail;
                    } catch (TaskFailure failure) {
                        if (!failure.key.equals("tool_needed") || !plan.profile().autoResupplyTools)
                            throw failure;
                        var tool = mining.toolRequest();
                        if (tool == null || !tool.craftable() && plan.supply() == null)
                            throw failure;
                        startSupply();
                        supplies.special = tool;
                    }
                }
            }
            case WAREHOUSING -> {
                if (depotTask == null) depotTask = new DepotTask(mc, station, plan);
                if (depotTask.tick()) {
                    revision = MiningProfileStore.revision();
                    if (plan.request().action == DepotTask.Action.LOCATE) return true;
                    finishing = true;
                    enter(RETURNING);
                } else detail = depotTask.detail;
            }
            case AUDITING -> {
                if (audit.tick(mc, station, plan)) {
                    finishing = true;
                    enter(RETURNING);
                } else
                    detail =
                            Component.translatable(
                                    "activity.orepilot.audit",
                                    audit.opened,
                                    audit.slots,
                                    audit.free);
            }
            case DEPOSITING -> {
                boolean done = warehouse.tick();
                revision = MiningProfileStore.revision();
                if (done) {
                    moved += warehouse.moved;
                    warehouse = null;
                    chooseNext();
                } else detail = warehouse.detail;
            }
            case CRAFTING, SUPPLYING -> {
                boolean complete = supplies.tick();
                if (supplies.created != null && plan.profile().craftingPosition.isBlank()) {
                    plan.profile().craftingPosition =
                            PositionCodec.encode(mc.level, supplies.created);
                    saveStation();
                }
                if (complete) {
                    supplies = null;
                    chooseNext();
                } else {
                    state = supplies.crafting() ? CRAFTING : SUPPLYING;
                    detail = supplies.detail;
                }
            }
            case RETURNING -> {
                if (!travel.reach(p, plan.home(), 2, false)) return false;
                if (plan.field() != null && !directReturn && expired)
                    throw TaskFailure.pause("field_time");
                if (plan.order() != null && !directReturn) {
                    var inventory = RecipeCatalog.inventory(mc);
                    String shortfall = plan.order().next(inventory);
                    if (shortfall == null) shortfall = plan.order().lost(inventory);
                    if (shortfall != null)
                        throw TaskFailure.pause("order_short", SourceGuide.label(shortfall));
                }
                return true;
            }
            default -> throw new IllegalStateException(state.name());
        }
        return false;
    }

    private boolean orderTick() {
        var order = plan.order();
        if (material != null && local == null && mining.confirming()) {
            mining.tick();
            return false;
        }
        var inventory = RecipeCatalog.inventory(mc);
        String next = order.activeLocal != null ? order.activeLocal : order.next(inventory);
        if (next == null) {
            String missing = order.lost(inventory);
            if (missing != null) throw TaskFailure.pause("order_lost", missing);
            return true;
        }
        if (!next.equals(material)) {
            mining.interrupt();
            mining.saveMemory();
            previousMined += mining.mined;
            mining.mined = 0;
            material = next;
            sinceYield = 0;
            bestShortfall = Integer.MAX_VALUE;
            var copy = plan.profile().copy(plan.profile().name);
            var source = order.plan.sources().get(next);
            travel.strictTravel = !source.method().digging();
            if (travel.strictTravel) {
                order.activeLocal = next;
                local = new LocalHarvest(mc, travel, plan, next);
                OrePilot.LOGGER.info("Collecting {} by {}", material, source.method());
                return false;
            }
            copy.oreTargets = source.blocks();
            var blocks = Targets.resolve(copy);
            copy.stopWhenTargetsExhausted =
                    blocks.stream()
                            .noneMatch(
                                    b ->
                                            b.defaultBlockState()
                                                    .is(
                                                            net.minecraft.tags.BlockTags
                                                                    .MINEABLE_WITH_PICKAXE));
            mining = new MiningJob(mc, travel, copy, blocks, plan.home());
            mining.requested = source.harvest();
            mining.demand = true;
            mining.expectedItem = next;
            mining.inferredSource = source.method() == Acquisition.TAGGED;
            if (next.equals("minecraft:moss_block") && order.mossPlot != null)
                mining.plot = new MossPlot(order.mossPlot);
            OrePilot.LOGGER.info(
                    "Collecting {} x{} using {}",
                    material,
                    order.missing(next, inventory),
                    source.harvest());
        }
        int missing = order.missing(material, inventory);
        if (local != null) {
            detail =
                    Component.translatable(
                            "activity.orepilot.demand",
                            SourceGuide.label(material),
                            missing,
                            LocalHarvest.label(order.plan.sources().get(material)));
            if (local.tick()) {
                previousMined += local.count();
                local = null;
                material = null;
            }
            return false;
        }
        if (missing < bestShortfall) {
            bestShortfall = missing;
            sinceYield = mining.mined;
        }
        var route = order.plan.sources().get(next);
        int limit =
                route.method() == Acquisition.TAGGED
                        ? 6
                        : next.equals("minecraft:flint") || next.endsWith("_seeds") ? 72 : 12;
        // A late drop from the last attempt must have time to reach the inventory.
        if (!mining.pendingPickup() && mining.mined - sinceYield >= limit)
            throw TaskFailure.pause("yield", SourceGuide.label(next));
        if (mining.tick()) throw TaskFailure.pause("order_short", SourceGuide.label(next));
        detail =
                Component.translatable(
                        "activity.orepilot.demand",
                        SourceGuide.label(material),
                        missing,
                        mining.detail);
        return false;
    }

    private void saveStation() {
        MiningProfileStore.save();
        revision = MiningProfileStore.revision();
        if (!MiningProfileStore.failure().isEmpty())
            throw TaskFailure.pause("profile_io", MiningProfileStore.failure());
    }

    private String taskName() {
        if (plan.request() != null) return "DEPOT_" + plan.request().action;
        return plan.field() != null ? plan.field().spec.kind().name() : plan.mode().name();
    }

    void record(AutomationState state, Component cause, boolean completed) {
        log.swings += survival.guard.swings;
        log.shots += survival.guard.shots;
        log.guards += survival.guard.blocks;
        log.replans += travel.replans;
        String status =
                state == IDLE
                        ? (directReturn ? "HOME" : completed ? "DONE" : "STOPPED")
                        : state.name();
        var report =
                log.snapshot(
                        taskName(),
                        status,
                        cause == null ? "" : cause.getString(),
                        elapsed,
                        mined(),
                        moved());
        ReportBook.save(
                ReportBook.path(world, plan.profile().dimension, plan.profile().name), report);
    }

    @Override
    public void close() {
        try {
            if (depotTask != null) depotTask.release();
            if (warehouse != null) warehouse.release();
            if (field != null) field.release();
            if (local != null) local.release();
            mining.release();
            hazard.release();
            survival.release();
            station.close();
            mining.saveMemory();
        } finally {
            driver.close();
        }
    }
}

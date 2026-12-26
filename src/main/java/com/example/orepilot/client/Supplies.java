package com.example.orepilot.client;

import com.example.orepilot.config.MiningProfile;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.StackedContents;
import net.minecraft.world.item.*;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;
import java.util.function.Predicate;

/** A supply operation starts with a designated chest and uses known recipes for any remainder. */
final class Supplies {
    record Need(
            Predicate<ItemStack> accepts,
            Component label,
            boolean tool,
            boolean craftable,
            int minimum) {
        Need(Predicate<ItemStack> accepts, Component label, boolean tool) {
            this(accepts, label, tool, true, 1);
        }

        int missing(LocalPlayer player) {
            int owned =
                    player.getInventory().items.stream()
                            .filter(accepts)
                            .mapToInt(ItemStack::getCount)
                            .sum();
            return Math.max(0, minimum - owned);
        }
    }

    static Need forBlock(net.minecraft.world.level.block.state.BlockState state, HarvestMode mode) {
        Predicate<ItemStack> valid =
                stack ->
                        !stack.isEmpty()
                                && InventoryManager.remainingDurabilityPercent(stack) >= 20
                                && InventoryManager.suitable(stack, state, mode);
        boolean shears = mode == HarvestMode.SHEARS || mode == HarvestMode.SILK_OR_SHEARS;
        boolean ordinary =
                valid.test(new ItemStack(Items.IRON_PICKAXE))
                        || valid.test(new ItemStack(Items.IRON_SWORD))
                        || valid.test(new ItemStack(Items.IRON_SHOVEL))
                        || valid.test(new ItemStack(Items.SHEARS));
        return new Need(
                valid,
                Component.translatable(
                        "supply.orepilot.for_block",
                        state.getBlock().getName(),
                        MiningJob.label(mode)),
                !shears,
                ordinary,
                1);
    }

    static Need need(LocalPlayer player, MiningProfile profile) {
        if (profile.autoResupplyTools && !InventoryManager.hasUsablePickaxe(player, 20))
            return new Need(
                    s ->
                            s.canPerformAction(net.minecraftforge.common.ToolActions.PICKAXE_DIG)
                                    && InventoryManager.remainingDurabilityPercent(s) >= 20,
                    Component.translatable("supply.orepilot.pickaxe"),
                    true);
        if (profile.autoResupplyFood
                && InventoryManager.countFood(player) < profile.minimumFoodCount)
            return new Need(
                    InventoryManager::safeFood,
                    Component.translatable("supply.orepilot.food"),
                    false,
                    true,
                    profile.minimumFoodCount);
        for (String raw : profile.customSupplyItems) {
            var id =
                    Targets.id(raw)
                            .filter(ForgeRegistries.ITEMS::containsKey)
                            .orElseThrow(() -> TaskFailure.pause("missing_item", raw));
            Item item = ForgeRegistries.ITEMS.getValue(id);
            if (InventoryManager.countItem(player, item) < profile.minimumCustomSupplyCount)
                return new Need(
                        stack -> stack.is(item),
                        item.getDescription(),
                        false,
                        true,
                        profile.minimumCustomSupplyCount);
        }
        return null;
    }

    private final Minecraft mc;
    private final StationAccess station;
    private final BlockPos home, supply, configuredTable;
    private final boolean chest;
    private final MiningProfile profile;
    private boolean checked;
    Need special;
    boolean provisionOnly;
    // Minimum quantities outside this operation's budget. Includes frame blocks still to place.
    Map<String, Integer> keep = Map.of();
    private BlockPos table, placement;
    BlockPos created;
    private CraftingRecipe recipe;
    private Item output;
    private ManualGrid manual;
    private int before, sent, taken, until, operations;
    private Item requested;
    private int startingCount, unsuccessful;
    Component detail = Component.empty();

    Supplies(
            Minecraft mc,
            StationAccess station,
            MiningProfile profile,
            BlockPos home,
            BlockPos supply,
            BlockPos configuredTable,
            boolean chest) {
        this.mc = mc;
        this.station = station;
        this.home = home;
        this.supply = supply;
        this.profile = profile;
        this.configuredTable = configuredTable;
        this.chest = chest;
        checked = supply == null;
    }

    boolean crafting() {
        return recipe != null || placement != null || station.pending != null;
    }

    boolean tick() {
        int now = station.travel.clock;
        if (now < until) return false;
        if (operations > 300) throw TaskFailure.pause("supply_loop");
        LocalPlayer p = mc.player;
        if (requested != null) {
            int received = InventoryManager.countItem(p, requested) - startingCount;
            if (received > 0) {
                unsuccessful = 0;
                station.log.supplied(
                        String.valueOf(ForgeRegistries.ITEMS.getKey(requested)), received);
            } else if (++unsuccessful >= 3) throw TaskFailure.pause("supply_rejected");
            requested = null;
        }
        if (station.pending != null) {
            detail =
                    Component.translatable(
                            "activity.orepilot.smelt",
                            station.pending.requested,
                            station.pending.pos.toShortString());
            if (station.pending.tick(mc, station)) {
                station.pending = null;
                checked = supply == null;
                until = now + 6;
            }
            return false;
        }
        if (recipe != null) {
            craft(now);
            return false;
        }
        if (placement != null) {
            if (station.place(placement, Items.CRAFTING_TABLE, Blocks.CRAFTING_TABLE)) {
                created = table = placement;
                placement = null;
            }
            return false;
        }
        if (special != null && special.missing(p) == 0) special = null;
        if (provisionOnly && special == null) {
            station.close();
            return true;
        }
        Need request =
                special != null
                        ? special
                        : chest
                                ? (InventoryManager.countItem(p, Items.CHEST) > 0
                                        ? null
                                        : new Need(
                                                s -> s.is(Items.CHEST),
                                                Items.CHEST.getDescription(),
                                                false))
                                : need(p, profile);
        if (request == null) {
            station.close();
            return true;
        }
        detail = Component.translatable("activity.orepilot.supply", request.label);
        if (!checked) {
            var menu = station.open(supply, false);
            if (menu == null) return false;
            for (var slot : menu.slots) {
                if (slot.container == p.getInventory() || !slot.hasItem() || !slot.mayPickup(p))
                    continue;
                if (request.accepts.test(slot.getItem())) {
                    withdraw(menu, slot, request.missing(p), now);
                    return false;
                }
            }
            if (request.craftable() && pullIngredients(menu, request, now)) return false;
            station.close();
            checked = true;
            until = now + 5;
            return false;
        }
        if (!request.craftable()) throw TaskFailure.pause("tool_needed", request.label());
        if (table == null
                && !station.travel.reach(
                        p,
                        provisionOnly && configuredTable != null ? configuredTable : home,
                        3,
                        false)) return false;
        if (p.getInventory().getFreeSlot() < 0) throw TaskFailure.pause("no_room");
        if (table == null) {
            if (configuredTable != null
                    && (provisionOnly || configuredTable.distSqr(home) <= 256)
                    && mc.level.getBlockState(configuredTable).is(Blocks.CRAFTING_TABLE))
                table = configuredTable;
            else table = StorageManager.table(mc.level, home, 8).orElse(null);
        }
        CraftingRecipe selected = find(request.accepts, request.tool);
        if (selected == null && forgeIron(request, null, now)) return false;
        if (selected == null
                && (request.tool && spendable(s -> s.is(Items.STICK)) < 2
                        || provisionOnly
                                && request.accepts.test(new ItemStack(Items.TORCH))
                                && spendable(s -> s.is(Items.STICK)) == 0)) {
            selected = find(s -> s.is(Items.STICK), false);
            if (selected == null) selected = planks();
        }
        if (selected == null
                && (provisionOnly || chest || request.tool)
                && spendable(s -> s.is(ItemTags.PLANKS)) < (chest || provisionOnly ? 8 : 3))
            selected = planks();
        if (selected == null) throw TaskFailure.pause("ingredients", request.label);
        if (!selected.canCraftInDimensions(2, 2) && table == null) {
            if (provisionOnly) throw TaskFailure.pause("portable_table_needed");
            if (InventoryManager.countItem(p, Items.CRAFTING_TABLE) > 0) {
                placement =
                        StorageManager.benchSpot(mc.level, home, p.blockPosition(), home)
                                .orElseThrow(() -> TaskFailure.pause("no_portable_placement"));
                return false;
            }
            selected = find(s -> s.is(Items.CRAFTING_TABLE), false);
            if (selected == null) selected = planks();
            if (selected == null || !selected.canCraftInDimensions(2, 2))
                throw TaskFailure.pause("portable_table_needed");
        }
        recipe = selected;
        output = result(recipe).getItem();
        detail = Component.translatable("activity.orepilot.craft", output.getDescription());
        sent = taken = -1;
        operations++;
        return false;
    }

    private void withdraw(
            net.minecraft.world.inventory.AbstractContainerMenu menu,
            net.minecraft.world.inventory.Slot slot,
            int amount,
            int now) {
        requested = slot.getItem().getItem();
        startingCount = InventoryManager.countItem(mc.player, requested);
        if (ContainerTransfer.transfer(mc, menu, slot, amount) == 0)
            throw TaskFailure.pause("no_room");
        operations++;
        until = now + 7;
    }

    /**
     * Match a complete recipe against the actual open container and the backpack. Shift only the
     * unmet quantities, one acknowledged move at a time.
     */
    private boolean pullIngredients(
            net.minecraft.world.inventory.AbstractContainerMenu menu, Need request, int now) {
        var p = mc.player;
        var onHand = contents();
        if (find(request.accepts, request.tool, onHand) != null) return false;
        var available = contents();
        for (var slot : menu.slots) {
            if (slot.container != p.getInventory()
                    && slot.isActive()
                    && slot.mayPickup(p)
                    && RecipeCatalog.basic(slot.getItem()))
                available.accountSimpleStack(slot.getItem());
        }
        var chosen = find(request.accepts, request.tool, available);
        if (chosen == null && forgeIron(request, menu, now)) return true;
        if (chosen == null && request.tool && InventoryManager.countItem(p, Items.STICK) < 2)
            chosen = find(s -> s.is(Items.STICK), false, available);
        if (chosen == null
                && (request.tool || chest)
                && InventoryManager.countPlanks(p) < (chest ? 8 : 3))
            chosen = find(s -> s.is(ItemTags.PLANKS), false, available);
        if (chosen == null) return false;
        return withdrawIngredients(menu, ingredients(available, chosen), now);
    }

    private Map<Item, Integer> ingredients(StackedContents available, CraftingRecipe chosen) {
        var match = new it.unimi.dsi.fastutil.ints.IntArrayList();
        if (!available.canCraft(chosen, match)) return Map.of();
        var ingredients = new LinkedHashMap<Item, Integer>();
        for (int id : match)
            if (id != 0)
                ingredients.merge(StackedContents.fromStackingIndex(id).getItem(), 1, Integer::sum);
        return ingredients;
    }

    private boolean withdrawIngredients(
            net.minecraft.world.inventory.AbstractContainerMenu menu,
            Map<Item, Integer> ingredients,
            int now) {
        var p = mc.player;
        for (var entry : ingredients.entrySet()) {
            Item item = entry.getKey();
            int held =
                    p.getInventory().items.stream()
                            .filter(s -> s.is(item) && RecipeCatalog.basic(s))
                            .mapToInt(ItemStack::getCount)
                            .sum();
            int shortfall = entry.getValue() - held;
            if (shortfall <= 0) continue;
            for (var slot : menu.slots) {
                if (slot.container == p.getInventory()
                        || !slot.isActive()
                        || !slot.mayPickup(p)
                        || !slot.getItem().is(item)
                        || !RecipeCatalog.basic(slot.getItem())) continue;
                withdraw(menu, slot, shortfall, now);
                return true;
            }
        }
        return false;
    }

    /** Permit a furnace only for a real tool recipe with all non-iron ingredients accounted for. */
    private boolean forgeIron(
            Need request, net.minecraft.world.inventory.AbstractContainerMenu menu, int now) {
        if (profile.furnacePosition.isBlank() || chest) return false;
        var at = RunPlan.location(mc, profile.furnacePosition);
        if (at == null || at.distSqr(home) > 1024) return false;
        var ironGear =
                Set.of(
                        Items.IRON_PICKAXE,
                        Items.IRON_SHOVEL,
                        Items.IRON_SWORD,
                        Items.SHEARS,
                        Items.SHIELD);
        if (ironGear.stream().noneMatch(i -> request.accepts.test(new ItemStack(i)))) return false;
        var stock = new HashMap<Item, Integer>();
        var possible = new StackedContents();
        for (var stack : mc.player.getInventory().items)
            if (RecipeCatalog.basic(stack)) {
                stock.merge(stack.getItem(), stack.getCount(), Integer::sum);
                possible.accountSimpleStack(stack);
            }
        if (menu != null)
            for (var slot : menu.slots) {
                if (slot.container == mc.player.getInventory()
                        || !slot.isActive()
                        || !slot.mayPickup(mc.player)
                        || !RecipeCatalog.basic(slot.getItem())) continue;
                var stack = slot.getItem();
                stock.merge(stack.getItem(), stack.getCount(), Integer::sum);
                possible.accountSimpleStack(stack);
            }
        // This is the recipe book's local quantity model only. No inventory is changed.
        possible.accountSimpleStack(new ItemStack(Items.IRON_INGOT, 3));
        var chosen =
                find(
                        s -> ironGear.contains(s.getItem()) && request.accepts.test(s),
                        request.tool,
                        possible);
        if (chosen == null) return false;
        var required = ingredients(possible, chosen);
        int have = stock.getOrDefault(Items.IRON_INGOT, 0);
        int n = required.getOrDefault(Items.IRON_INGOT, 0) - have;
        if (n < 1 || n > 3 || stock.getOrDefault(Items.RAW_IRON, 0) < n) return false;
        var fuel = stock.getOrDefault(Items.CHARCOAL, 0) > 0 ? Items.CHARCOAL : Items.COAL;
        if (stock.getOrDefault(fuel, 0) < 1) return false;
        required.put(Items.IRON_INGOT, have);
        required.merge(Items.RAW_IRON, n, Integer::sum);
        required.merge(fuel, 1, Integer::sum);
        if (menu != null) return withdrawIngredients(menu, required, now);
        station.pending = new IronBatch(at, n, fuel);
        operations++;
        return true;
    }

    private CraftingRecipe planks() {
        return InventoryManager.countLogs(mc.player) > 0
                ? find(s -> s.is(ItemTags.PLANKS), false)
                : null;
    }

    private void craft(int now) {
        var p = mc.player;
        boolean small = recipe.canCraftInDimensions(2, 2);
        var menu = small ? p.inventoryMenu : station.open(table, true);
        if (menu == null) return;
        if (menu != p.containerMenu || !menu.getCarried().isEmpty())
            throw TaskFailure.pause("menu_changed");
        if (sent < 0) {
            for (int i = 0; i <= (small ? 4 : 9); i++) {
                if (menu.getSlot(i).hasItem()) throw TaskFailure.pause("grid_busy");
            }
            before = InventoryManager.countItem(p, output);
            if (p.getRecipeBook().contains(recipe) && !manualRequired(recipe))
                mc.gameMode.handlePlaceRecipe(menu.containerId, recipe, false);
            else manual = new ManualGrid(contents(), recipe, small ? 2 : 3);
            sent = now;
            return;
        }
        if (manual != null) {
            if (!manual.step(mc, menu)) {
                until = now + 2;
                return;
            }
            manual = null;
            sent = now;
        }
        if (now - sent > 100) throw TaskFailure.pause("recipe_rejected", output.getDescription());
        if (taken < 0 && now - sent >= 3 && menu.getSlot(0).hasItem()) {
            if (!menu.getSlot(0).getItem().is(output)) throw TaskFailure.pause("menu_changed");
            InventoryManager.quickMove(mc, p, menu, 0);
            taken = now;
        }
        if (taken >= 0 && now - taken >= 6 && InventoryManager.countItem(p, output) > before) {
            station.log.crafted(
                    String.valueOf(ForgeRegistries.ITEMS.getKey(output)),
                    InventoryManager.countItem(p, output) - before);
            station.close();
            checked = supply == null;
            recipe = null;
            until = now + 4;
        }
    }

    private ItemStack result(CraftingRecipe r) {
        return r.getResultItem(mc.level.registryAccess());
    }

    private CraftingRecipe find(Predicate<ItemStack> desired, boolean tool) {
        return find(desired, tool, contents());
    }

    private boolean manualRequired(CraftingRecipe candidate) {
        for (var s : mc.player.getInventory().items) {
            if (s.isEmpty() || RecipeCatalog.basic(s) && !keep.containsKey(RecipeCatalog.id(s)))
                continue;
            if (candidate.getIngredients().stream().anyMatch(i -> i.test(s))) return true;
        }
        return false;
    }

    private int spendable(Predicate<ItemStack> accepts) {
        int count = 0;
        var held = new HashMap<>(keep);
        for (var stack : mc.player.getInventory().items)
            if (RecipeCatalog.basic(stack) && accepts.test(stack)) count += available(stack, held);
        return count;
    }

    private static int available(ItemStack s, Map<String, Integer> held) {
        String id = RecipeCatalog.id(s);
        int reserved = held.getOrDefault(id, 0);
        if (reserved == 0) return s.getCount();
        int keep = Math.min(reserved, s.getCount());
        held.put(id, reserved - keep);
        return s.getCount() - keep;
    }

    private StackedContents contents() {
        var inventory = new StackedContents();
        var held = new HashMap<>(keep);
        for (var stack : mc.player.getInventory().items)
            if (RecipeCatalog.basic(stack)) {
                int allowed = available(stack, held);
                if (allowed > 0) inventory.accountSimpleStack(stack.copyWithCount(allowed));
            }
        return inventory;
    }

    private CraftingRecipe find(
            Predicate<ItemStack> desired, boolean tool, StackedContents inventory) {
        CraftingRecipe best = null;
        int bestScore = -1;
        for (CraftingRecipe candidate :
                mc.level.getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING)) {
            if (candidate.isSpecial()
                    || !candidate.canCraftInDimensions(3, 3)
                    || !ManualGrid.supports(candidate)
                            && (!mc.player.getRecipeBook().contains(candidate)
                                    || manualRequired(candidate))) continue;
            var stack = result(candidate);
            if (stack.isEmpty() || !desired.test(stack)) continue;
            int score = stack.getCount();
            if (tool) {
                // Reserve precious resources unless a specific tool was explicitly requested.
                score =
                        stack.is(Items.IRON_PICKAXE)
                                        || stack.is(Items.IRON_SHOVEL)
                                        || stack.is(Items.IRON_SWORD)
                                ? 3
                                : stack.is(Items.STONE_PICKAXE)
                                                || stack.is(Items.STONE_SHOVEL)
                                                || stack.is(Items.STONE_SWORD)
                                        ? 2
                                        : stack.is(Items.WOODEN_PICKAXE)
                                                        || stack.is(Items.WOODEN_SHOVEL)
                                                        || stack.is(Items.WOODEN_SWORD)
                                                ? 1
                                                : -1;
            } else if (stack.isEdible() && stack.getFoodProperties(mc.player) != null) {
                score += stack.getFoodProperties(mc.player).getNutrition() * 10;
            }
            if (score > bestScore && inventory.canCraft(candidate, null)) {
                best = candidate;
                bestScore = score;
            }
        }
        return best;
    }
}

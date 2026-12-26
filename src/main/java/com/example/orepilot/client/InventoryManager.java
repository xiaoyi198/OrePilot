package com.example.orepilot.client;

import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.OptionalInt;
import java.util.function.Predicate;

public final class InventoryManager {
    public static double occupiedRatio(LocalPlayer player) {
        Inventory inventory = player.getInventory();
        long occupied = inventory.items.stream().filter(stack -> !stack.isEmpty()).count();
        return occupied / (double) inventory.items.size();
    }

    public static int countDepositableStacks(LocalPlayer player, Predicate<ItemStack> cargo) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && cargo.test(stack)) {
                count++;
            }
        }
        return count;
    }

    public static int countDepositableItems(LocalPlayer player, Predicate<ItemStack> cargo) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && cargo.test(stack)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    public static OptionalInt findHotbarFood(LocalPlayer player) {
        return findHotbar(player, InventoryManager::safeFood);
    }

    public static boolean moveFoodToHotbar(Minecraft minecraft, LocalPlayer player) {
        return moveMatchingToHotbar(minecraft, player, InventoryManager::safeFood);
    }

    public static OptionalInt selectWeapon(LocalPlayer player) {
        OptionalInt weapon = findHotbar(player, InventoryManager::isMelee);
        weapon.ifPresent(slot -> player.getInventory().selected = slot);
        return weapon;
    }

    public static boolean moveWeaponToHotbar(Minecraft minecraft, LocalPlayer player) {
        return moveMatchingToHotbar(minecraft, player, InventoryManager::isMelee);
    }

    public static OptionalInt findHotbarChest(LocalPlayer player) {
        return findHotbar(player, stack -> stack.is(Items.CHEST));
    }

    public static OptionalInt findHotbarCraftingTable(LocalPlayer player) {
        return findHotbar(player, stack -> stack.is(Items.CRAFTING_TABLE));
    }

    public static int countPlanks(LocalPlayer player) {
        return player.getInventory().items.stream()
                .filter(stack -> stack.is(ItemTags.PLANKS))
                .mapToInt(ItemStack::getCount)
                .sum();
    }

    public static int countLogs(LocalPlayer player) {
        return player.getInventory().items.stream()
                .filter(stack -> stack.is(ItemTags.LOGS))
                .mapToInt(ItemStack::getCount)
                .sum();
    }

    public static int countItem(LocalPlayer player, Item item) {
        return player.getInventory().items.stream()
                .filter(stack -> stack.is(item))
                .mapToInt(ItemStack::getCount)
                .sum();
    }

    public static boolean hasUsablePickaxe(LocalPlayer player, int minimumRemainingPercent) {
        return player.getInventory().items.stream()
                .anyMatch(stack -> isUsablePickaxe(stack, minimumRemainingPercent));
    }

    public static int countFood(LocalPlayer player) {
        return player.getInventory().items.stream()
                .filter(InventoryManager::safeFood)
                .mapToInt(ItemStack::getCount)
                .sum();
    }

    public static int remainingDurabilityPercent(ItemStack stack) {
        if (!stack.isDamageableItem() || stack.getMaxDamage() <= 0) {
            return 100;
        }
        return Math.max(
                0, (stack.getMaxDamage() - stack.getDamageValue()) * 100 / stack.getMaxDamage());
    }

    public static int highestPickaxeDurabilityPercent(LocalPlayer player) {
        return player.getInventory().items.stream()
                .filter(
                        stack ->
                                !stack.isEmpty() && stack.canPerformAction(ToolActions.PICKAXE_DIG))
                .mapToInt(InventoryManager::remainingDurabilityPercent)
                .max()
                .orElse(-1);
    }

    private static boolean isUsablePickaxe(ItemStack stack, int minimumRemainingPercent) {
        return !stack.isEmpty()
                && stack.canPerformAction(ToolActions.PICKAXE_DIG)
                && remainingDurabilityPercent(stack) >= minimumRemainingPercent;
    }

    public static void quickMove(
            Minecraft minecraft, LocalPlayer player, AbstractContainerMenu menu, int slot) {
        if (minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryMouseClick(
                    menu.containerId, slot, 0, ClickType.QUICK_MOVE, player);
        }
    }

    public static boolean isProtected(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        if (item instanceof DiggerItem
                || isWeapon(stack)
                || item instanceof ShieldItem
                || stack.isEdible()
                || stack.hasTag()
                || stack.getMaxStackSize() == 1
                || item instanceof BlockItem block
                        && block.getBlock().defaultBlockState().hasBlockEntity()) {
            return true;
        }
        if (stack.is(ItemTags.LOGS)
                || stack.is(ItemTags.PLANKS)
                || stack.is(ItemTags.ARROWS)
                || stack.is(Items.CHEST)
                || stack.is(Items.CRAFTING_TABLE)) {
            return true;
        }
        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(item);
        if (itemId == null
                || stack.is(Items.STICK)
                || stack.is(Items.TORCH)
                || stack.is(Items.WATER_BUCKET)
                || stack.hasCustomHoverName()
                || stack.isEnchanted()
                || stack.isDamageableItem()
                || stack.is(Items.TOTEM_OF_UNDYING)) return true;
        String id = itemId.toString();
        return OrePilotConfig.PROTECTED_ITEMS.get().contains(id)
                || AutomationController.INSTANCE.currentProfile().customSupplyItems.contains(id);
    }

    private static boolean isMelee(ItemStack stack) {
        return stack.getItem() instanceof SwordItem
                || stack.getItem() instanceof AxeItem
                || stack.getItem() instanceof TridentItem;
    }

    private static boolean isWeapon(ItemStack stack) {
        Item item = stack.getItem();
        return item instanceof SwordItem
                || item instanceof AxeItem
                || item instanceof BowItem
                || item instanceof CrossbowItem
                || item instanceof TridentItem;
    }

    static OptionalInt findHotbar(LocalPlayer player, Predicate<ItemStack> predicate) {
        for (int index = 0; index < Inventory.getSelectionSize(); index++) {
            if (predicate.test(player.getInventory().getItem(index))) {
                return OptionalInt.of(index);
            }
        }
        return OptionalInt.empty();
    }

    static boolean moveMatchingToHotbar(
            Minecraft minecraft, LocalPlayer player, Predicate<ItemStack> predicate) {
        Inventory inventory = player.getInventory();
        int sourceInventoryIndex = -1;
        for (int index = Inventory.getSelectionSize(); index < inventory.items.size(); index++) {
            if (!DepotBook.carrying(index) && predicate.test(inventory.getItem(index))) {
                sourceInventoryIndex = index;
                break;
            }
        }
        if (sourceInventoryIndex < 0
                || minecraft.gameMode == null
                || player.containerMenu != player.inventoryMenu
                || !player.inventoryMenu.getCarried().isEmpty()) {
            return false;
        }

        int targetHotbar = DepotBook.carrying(inventory.selected) ? -1 : inventory.selected;
        for (int index = 0; index < Inventory.getSelectionSize(); index++) {
            if (DepotBook.carrying(index)) continue;
            if (targetHotbar < 0) targetHotbar = index;
            if (inventory.getItem(index).isEmpty()) {
                targetHotbar = index;
                break;
            }
        }
        if (targetHotbar < 0) return false;
        for (Slot slot : player.inventoryMenu.slots) {
            if (slot.container == inventory && slot.getContainerSlot() == sourceInventoryIndex) {
                minecraft.gameMode.handleInventoryMouseClick(
                        player.inventoryMenu.containerId,
                        slot.index,
                        targetHotbar,
                        ClickType.SWAP,
                        player);
                return true;
            }
        }
        return false;
    }

    static boolean safeFood(ItemStack stack) {
        if (!stack.isEdible()
                || stack.hasCustomHoverName()
                || stack.is(Items.GOLDEN_APPLE)
                || stack.is(Items.ENCHANTED_GOLDEN_APPLE)
                || stack.is(Items.CHORUS_FRUIT)
                || stack.is(Items.SUSPICIOUS_STEW)) return false;
        var food = stack.getFoodProperties(Minecraft.getInstance().player);
        return food != null && food.getNutrition() > 0 && food.getEffects().isEmpty();
    }

    static boolean canHarvest(LocalPlayer player, BlockState state) {
        if (!state.requiresCorrectToolForDrops()) return true;
        for (var stack : player.getInventory().items) {
            if (!stack.isEmpty() && stack.isCorrectToolForDrops(state) && usable(stack))
                return true;
        }
        return false;
    }

    private static boolean usable(ItemStack item) {
        return !item.isDamageableItem() || item.getMaxDamage() - item.getDamageValue() > 1;
    }

    static int silk(ItemStack stack) {
        return stack.isEmpty()
                ? 0
                : EnchantmentHelper.getItemEnchantmentLevel(Enchantments.SILK_TOUCH, stack);
    }

    static int fortune(ItemStack stack) {
        return stack.isEmpty()
                ? 0
                : EnchantmentHelper.getItemEnchantmentLevel(Enchantments.BLOCK_FORTUNE, stack);
    }

    static boolean suitable(ItemStack item, BlockState state, HarvestMode preference) {
        if (!usable(item)
                || state.requiresCorrectToolForDrops() && !item.isCorrectToolForDrops(state))
            return false;
        boolean shears = item.canPerformAction(ToolActions.SHEARS_DIG);
        if (preference == HarvestMode.SHEARS && !shears
                || preference == HarvestMode.SILK_OR_SHEARS && !shears && silk(item) == 0
                || preference == HarvestMode.SHOVEL
                        && !item.canPerformAction(ToolActions.SHOVEL_DIG)
                || preference == HarvestMode.BLADE && !(item.getItem() instanceof SwordItem)
                || preference == HarvestMode.DROPS && shears) return false;
        return preference.accepts(
                new HarvestMode.Tool(-1, silk(item), fortune(item), 0, 100, false));
    }

    static HarvestMode.Tool best(LocalPlayer player, BlockState state, HarvestMode preference) {
        HarvestMode.Tool best = null;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.items.size(); i++) {
            var item = inventory.getItem(i);
            if (!suitable(item, state, preference)) continue;
            int silk = silk(item);
            float speed = item.getDestroySpeed(state);
            if (speed <= 1
                    && item.isDamageableItem()
                    && !state.requiresCorrectToolForDrops()
                    && preference == HarvestMode.AUTO) speed = 0.5f;
            best =
                    preference.better(
                            best,
                            new HarvestMode.Tool(
                                    i,
                                    silk,
                                    fortune(item),
                                    speed,
                                    remainingDurabilityPercent(item),
                                    i == inventory.selected));
        }
        return best;
    }

    static boolean equipBest(
            Minecraft mc, LocalPlayer player, BlockState state, HarvestMode preference) {
        var best = best(player, state, preference);
        if (best == null)
            throw TaskFailure.pause("harvest", state.getBlock().getName(), preference.name());
        var inventory = player.getInventory();
        if (best.slot() < Inventory.getSelectionSize()) {
            inventory.selected = best.slot();
            return true;
        }
        ItemStack chosen = inventory.getItem(best.slot());
        moveMatchingToHotbar(mc, player, stack -> stack == chosen);
        return false;
    }

    static boolean select(Minecraft mc, Predicate<ItemStack> accept) {
        var hotbar = findHotbar(mc.player, accept);
        if (hotbar.isPresent()) {
            mc.player.getInventory().selected = hotbar.getAsInt();
            return true;
        }
        if (!moveMatchingToHotbar(mc, mc.player, accept)) throw TaskFailure.pause("missing_supply");
        return false;
    }

    private InventoryManager() {}
}

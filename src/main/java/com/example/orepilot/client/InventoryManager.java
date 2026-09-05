package com.example.orepilot.client;

import com.example.orepilot.config.OrePilotConfig;
import com.example.orepilot.config.MiningProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashSet;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Predicate;

public final class InventoryManager {
    public static double occupiedRatio(LocalPlayer player) {
        Inventory inventory = player.getInventory();
        long occupied = inventory.items.stream().filter(stack -> !stack.isEmpty()).count();
        return occupied / (double) inventory.items.size();
    }

    public static int countDepositableStacks(LocalPlayer player) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && !isProtected(stack)) {
                count++;
            }
        }
        return count;
    }

    public static int countDepositableItems(LocalPlayer player) {
        int count = 0;
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty() && !isProtected(stack)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    public static OptionalInt nextDepositableMenuSlot(AbstractContainerMenu menu, LocalPlayer player) {
        Inventory inventory = player.getInventory();
        for (Slot slot : menu.slots) {
            if (slot.container == inventory && slot.hasItem() && !isProtected(slot.getItem())) {
                return OptionalInt.of(slot.index);
            }
        }
        return OptionalInt.empty();
    }

    public static OptionalInt findHotbarFood(LocalPlayer player) {
        return findHotbar(player, ItemStack::isEdible);
    }

    public static boolean moveFoodToHotbar(Minecraft minecraft, LocalPlayer player) {
        return moveMatchingToHotbar(minecraft, player, ItemStack::isEdible);
    }

    public static OptionalInt selectWeapon(LocalPlayer player) {
        OptionalInt weapon = findHotbar(player, InventoryManager::isWeapon);
        weapon.ifPresent(slot -> player.getInventory().selected = slot);
        return weapon;
    }

    public static boolean moveWeaponToHotbar(Minecraft minecraft, LocalPlayer player) {
        return moveMatchingToHotbar(minecraft, player, InventoryManager::isWeapon);
    }

    public static OptionalInt findHotbarChest(LocalPlayer player) {
        return findHotbar(player, stack -> stack.is(Items.CHEST));
    }

    public static boolean moveChestToHotbar(Minecraft minecraft, LocalPlayer player) {
        return moveMatchingToHotbar(minecraft, player, stack -> stack.is(Items.CHEST));
    }

    public static OptionalInt findHotbarCraftingTable(LocalPlayer player) {
        return findHotbar(player, stack -> stack.is(Items.CRAFTING_TABLE));
    }

    public static boolean moveCraftingTableToHotbar(Minecraft minecraft, LocalPlayer player) {
        return moveMatchingToHotbar(minecraft, player, stack -> stack.is(Items.CRAFTING_TABLE));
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

    public static int countUsablePickaxes(LocalPlayer player, int minimumRemainingPercent) {
        return (int) player.getInventory().items.stream()
                .filter(stack -> isUsablePickaxe(stack, minimumRemainingPercent))
                .count();
    }

    public static int countFood(LocalPlayer player) {
        return player.getInventory().items.stream()
                .filter(ItemStack::isEdible)
                .mapToInt(ItemStack::getCount)
                .sum();
    }

    public static int remainingDurabilityPercent(ItemStack stack) {
        if (!stack.isDamageableItem() || stack.getMaxDamage() <= 0) {
            return 100;
        }
        return Math.max(0, (stack.getMaxDamage() - stack.getDamageValue()) * 100 / stack.getMaxDamage());
    }

    public static int lowestPickaxeDurabilityPercent(LocalPlayer player) {
        return player.getInventory().items.stream()
                .filter(stack -> !stack.isEmpty() && stack.getItem() instanceof PickaxeItem)
                .mapToInt(InventoryManager::remainingDurabilityPercent)
                .min()
                .orElse(0);
    }

    public static int highestPickaxeDurabilityPercent(LocalPlayer player) {
        return player.getInventory().items.stream()
                .filter(stack -> !stack.isEmpty() && stack.getItem() instanceof PickaxeItem)
                .mapToInt(InventoryManager::remainingDurabilityPercent)
                .max()
                .orElse(-1);
    }

    public static boolean hasRecipeMaterials(LocalPlayer player,
                                              java.util.List<net.minecraft.world.item.crafting.Ingredient> ingredients) {
        Map<Item, Integer> available = new HashMap<>();
        for (ItemStack stack : player.getInventory().items) {
            if (!stack.isEmpty()) {
                available.merge(stack.getItem(), stack.getCount(), Integer::sum);
            }
        }
        return ingredients.stream()
                .filter(ingredient -> !ingredient.isEmpty())
                .sorted(java.util.Comparator.comparingInt(
                        ingredient -> ingredient.getItems().length
                ))
                .allMatch(ingredient -> consumeIngredient(available, ingredient));
    }

    private static boolean consumeIngredient(Map<Item, Integer> available,
                                             net.minecraft.world.item.crafting.Ingredient ingredient) {
        for (ItemStack option : ingredient.getItems()) {
            int count = available.getOrDefault(option.getItem(), 0);
            if (count > 0) {
                available.put(option.getItem(), count - 1);
                return true;
            }
        }
        return false;
    }

    private static boolean isUsablePickaxe(ItemStack stack, int minimumRemainingPercent) {
        return !stack.isEmpty() && stack.getItem() instanceof PickaxeItem
                && remainingDurabilityPercent(stack) >= minimumRemainingPercent;
    }

    public static void quickMove(Minecraft minecraft, LocalPlayer player, AbstractContainerMenu menu, int slot) {
        if (minecraft.gameMode != null) {
            minecraft.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.QUICK_MOVE, player);
        }
    }

    public static boolean isProtected(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        if (item instanceof DiggerItem || isWeapon(stack) || item instanceof ShieldItem || stack.isEdible()) {
            return true;
        }
        if (stack.is(ItemTags.LOGS) || stack.is(ItemTags.PLANKS)
                || stack.is(Items.CHEST) || stack.is(Items.CRAFTING_TABLE)
        ) {
            return true;
        }
        ResourceLocation itemId = ForgeRegistries.ITEMS.getKey(item);
        return itemId != null && configuredProtectedItemIds().contains(itemId.toString());
    }

    private static boolean isWeapon(ItemStack stack) {
        Item item = stack.getItem();
        return item instanceof SwordItem || item instanceof AxeItem || item instanceof BowItem
                || item instanceof CrossbowItem || item instanceof TridentItem;
    }

    private static OptionalInt findHotbar(LocalPlayer player, Predicate<ItemStack> predicate) {
        for (int index = 0; index < Inventory.getSelectionSize(); index++) {
            if (predicate.test(player.getInventory().getItem(index))) {
                return OptionalInt.of(index);
            }
        }
        return OptionalInt.empty();
    }

    private static boolean moveMatchingToHotbar(Minecraft minecraft, LocalPlayer player,
                                                Predicate<ItemStack> predicate) {
        Inventory inventory = player.getInventory();
        int sourceInventoryIndex = -1;
        for (int index = Inventory.getSelectionSize(); index < inventory.items.size(); index++) {
            if (predicate.test(inventory.getItem(index))) {
                sourceInventoryIndex = index;
                break;
            }
        }
        if (sourceInventoryIndex < 0 || minecraft.gameMode == null) {
            return false;
        }

        int targetHotbar = inventory.selected;
        for (int index = 0; index < Inventory.getSelectionSize(); index++) {
            if (inventory.getItem(index).isEmpty()) {
                targetHotbar = index;
                break;
            }
        }
        for (Slot slot : player.inventoryMenu.slots) {
            if (slot.container == inventory && slot.getContainerSlot() == sourceInventoryIndex) {
                minecraft.gameMode.handleInventoryMouseClick(
                        player.inventoryMenu.containerId, slot.index, targetHotbar, ClickType.SWAP, player
                );
                return true;
            }
        }
        return false;
    }

    private static Set<String> configuredProtectedItemIds() {
        Set<String> result = new HashSet<>(OrePilotConfig.PROTECTED_ITEMS.get());
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level != null) {
            MiningProfile profile = AutomationController.INSTANCE.currentProfile();
            if (profile.customSupplyItems != null) {
                result.addAll(profile.customSupplyItems);
            }
        }
        return result;
    }

    private InventoryManager() {
    }
}

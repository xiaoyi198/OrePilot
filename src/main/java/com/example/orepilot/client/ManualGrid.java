package com.example.orepilot.client;

import it.unimi.dsi.fastutil.ints.IntArrayList;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.StackedContents;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;

/** For ordinary recipes not yet in the recipe book. Never synthesize the output slot. */
final class ManualGrid {
    private final IntArrayList ingredients = new IntArrayList();
    private final int grid, columns;
    private int index;

    ManualGrid(StackedContents contents, CraftingRecipe recipe, int grid) {
        this.grid = grid;
        columns = recipe instanceof ShapedRecipe shaped ? shaped.getWidth() : grid;
        if (columns < 1
                || columns > grid
                || !contents.canCraft(recipe, ingredients)
                || ingredients.isEmpty()
                || ingredients.size() > grid * columns)
            throw TaskFailure.pause("recipe_grid_failed");
    }

    static boolean supports(CraftingRecipe recipe) {
        return recipe instanceof ShapedRecipe || recipe instanceof ShapelessRecipe;
    }

    boolean step(Minecraft mc, AbstractContainerMenu menu) {
        while (index < ingredients.size() && ingredients.getInt(index) == 0) index++;
        if (index >= ingredients.size()) return true;
        int id = ingredients.getInt(index);
        int dest = 1 + (index / columns) * grid + index % columns;
        var target = menu.getSlot(dest);
        if (!menu.getCarried().isEmpty() || target.hasItem())
            throw TaskFailure.pause("menu_changed");
        for (var slot : menu.slots) {
            var stack = slot.getItem();
            if (slot.container != mc.player.getInventory()
                    || slot.getContainerSlot() >= 36
                    || !RecipeCatalog.basic(stack)
                    || StackedContents.getStackingIndex(stack) != id
                    || !slot.mayPickup(mc.player)
                    || !target.mayPlace(stack)) continue;
            // Keep pickup, one right click and return together so the cursor is free between ticks.
            click(mc, menu, slot.index, 0);
            click(mc, menu, dest, 1);
            if (!menu.getCarried().isEmpty()) click(mc, menu, slot.index, 0);
            if (menu.getCarried().isEmpty() && target.hasItem()) {
                index++;
                return false;
            }
            break;
        }
        throw TaskFailure.pause("recipe_grid_failed");
    }

    private static void click(Minecraft mc, AbstractContainerMenu menu, int slot, int button) {
        mc.gameMode.handleInventoryMouseClick(
                menu.containerId, slot, button, ClickType.PICKUP, mc.player);
    }
}

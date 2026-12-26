package com.example.orepilot.client;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractFurnaceMenu;
import net.minecraft.world.inventory.BlastFurnaceMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** A small, accounted iron run in the user's explicitly assigned furnace. */
final class IronBatch {
    final BlockPos pos;
    final int requested;
    private int inserted, wait, elapsed;
    private int before = -1, mismatch;
    private boolean fuelSent;
    private final Item fuel;

    IronBatch(BlockPos pos, int requested, Item fuel) {
        if (requested < 1 || requested > 3 || fuel != Items.COAL && fuel != Items.CHARCOAL)
            throw new IllegalArgumentException("Invalid furnace batch");
        this.pos = pos;
        this.requested = requested;
        this.fuel = fuel;
    }

    static boolean supported(BlockState state) {
        return state.is(Blocks.FURNACE) || state.is(Blocks.BLAST_FURNACE);
    }

    private static boolean recipe(Minecraft mc, AbstractFurnaceMenu menu) {
        var input = new ItemStack(Items.RAW_IRON);
        var manager = mc.level.getRecipeManager();
        java.util.List<? extends AbstractCookingRecipe> recipes =
                menu instanceof BlastFurnaceMenu
                        ? manager.getAllRecipesFor(RecipeType.BLASTING)
                        : manager.getAllRecipesFor(RecipeType.SMELTING);
        for (var r : recipes) {
            if (r.getIngredients().size() != 1 || !r.getIngredients().get(0).test(input)) continue;
            var out = r.getResultItem(mc.level.registryAccess());
            return out.is(Items.IRON_INGOT) && out.getCount() == 1 && RecipeCatalog.basic(out);
        }
        return false;
    }

    private int insert(Minecraft mc, AbstractFurnaceMenu menu, Item item, int slot, int count) {
        for (var from : menu.slots) {
            if (from.container != mc.player.getInventory()
                    || !from.getItem().is(item)
                    || !RecipeCatalog.basic(from.getItem())) continue;
            int sent = ContainerTransfer.transferTo(mc, menu, from, menu.getSlot(slot), count);
            if (sent > 0) {
                wait = 8;
                return sent;
            }
        }
        throw TaskFailure.pause("smelt_missing");
    }

    private TaskFailure changed() {
        return TaskFailure.pause("furnace_changed", pos.toShortString());
    }

    boolean tick(Minecraft mc, StationAccess station) {
        if (wait > 0) {
            wait--;
            return false;
        }
        var menu = station.furnace(pos);
        if (menu == null) return false;
        if (++elapsed > 1400) throw TaskFailure.pause("smelt_timeout", pos.toShortString());
        ItemStack raw = menu.getSlot(0).getItem(),
                burn = menu.getSlot(1).getItem(),
                ingots = menu.getSlot(2).getItem();
        if (before >= 0) {
            int moved = InventoryManager.countItem(mc.player, Items.IRON_INGOT) - before;
            if (moved == requested && ingots.isEmpty()) {
                station.log.crafted("minecraft:iron_ingot", moved);
                station.close();
                return true;
            }
            if (++mismatch > 30) throw changed();
            return false;
        }
        if (inserted == 0) {
            if (!raw.isEmpty() || !burn.isEmpty() || !ingots.isEmpty())
                throw TaskFailure.pause("furnace_busy", pos.toShortString());
            if (!recipe(mc, menu)) throw TaskFailure.pause("smelt_recipe");
            if (mc.player.getInventory().getFreeSlot() < 0) throw TaskFailure.pause("no_room");
        }
        // A furnace is not a general stock source. The sum of input and output
        // must always equal our own insertion, including after a combat interruption.
        if (!raw.isEmpty() && (!raw.is(Items.RAW_IRON) || !RecipeCatalog.basic(raw))
                || !ingots.isEmpty()
                        && (!ingots.is(Items.IRON_INGOT) || !RecipeCatalog.basic(ingots))
                || !burn.isEmpty() && (!fuelSent || !burn.is(fuel) || burn.getCount() != 1))
            throw changed();
        if (raw.getCount() + ingots.getCount() != inserted) {
            if (++mismatch > 12) throw changed();
            return false;
        }
        mismatch = 0;
        if (inserted < requested) {
            inserted += insert(mc, menu, Items.RAW_IRON, 0, requested - inserted);
        } else if (ingots.getCount() == requested) {
            before = InventoryManager.countItem(mc.player, Items.IRON_INGOT);
            InventoryManager.quickMove(mc, mc.player, menu, 2);
            wait = 8;
        } else if (!menu.isLit() && burn.isEmpty()) {
            if (fuelSent) throw TaskFailure.pause("smelt_timeout", pos.toShortString());
            insert(mc, menu, fuel, 1, 1);
            fuelSent = true;
        }
        return false;
    }
}

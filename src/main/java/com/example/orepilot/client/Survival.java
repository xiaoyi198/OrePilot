package com.example.orepilot.client;

import com.example.orepilot.config.OrePilotConfig;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;

final class Survival {
    private final Minecraft mc;
    private final Travel travel;
    private boolean eating;
    private int eatStart, eatCooldown;
    final Guard guard;
    private final MaterialOrder order;

    Survival(Minecraft mc, Travel travel, MaterialOrder order) {
        this.order = order;
        guard = new Guard(mc, travel, order);
        this.mc = mc;
        this.travel = travel;
    }

    boolean ration(net.minecraft.world.item.ItemStack s) {
        return !DepotBook.carrying(s)
                && InventoryManager.safeFood(s)
                && (order == null
                        || !order.required.containsKey(RecipeCatalog.id(s))
                                && !order.reserved.containsKey(RecipeCatalog.id(s)));
    }

    boolean hasFood() {
        return mc.player.getInventory().items.stream().anyMatch(this::ration);
    }

    boolean eat(boolean recovering) {
        var p = mc.player;
        if (eating) {
            if (!p.isUsingItem()
                    || p.getUsedItemHand() != InteractionHand.MAIN_HAND
                    || !p.getUseItem().isEdible()
                    || travel.clock - eatStart > 80) {
                release();
                eatCooldown = travel.clock + 10;
                return false;
            }
            return true;
        }
        if (travel.clock < eatCooldown
                || !OrePilotConfig.AUTO_EAT.get()
                || p.isUsingItem()
                || p.getFoodData().getFoodLevel()
                        > (recovering ? 19 : OrePilotConfig.EAT_AT_HUNGER.get())
                || p.containerMenu != p.inventoryMenu
                || mc.screen != null) return false;
        var food = InventoryManager.findHotbar(p, this::ration);
        if (food.isEmpty()) {
            eatCooldown = travel.clock + 10;
            return InventoryManager.moveMatchingToHotbar(mc, p, this::ration);
        }
        travel.stop();
        p.getInventory().selected = food.getAsInt();
        if (mc.gameMode.useItem(p, InteractionHand.MAIN_HAND).consumesAction()) {
            eating = true;
            mc.options.keyUse.setDown(true);
            eatStart = travel.clock;
        } else eatCooldown = travel.clock + 40;
        return eating;
    }

    void release() {
        guard.release();
        if (eating) {
            mc.options.keyUse.setDown(false);
            if (mc.player != null && mc.player.isUsingItem() && mc.gameMode != null)
                mc.gameMode.releaseUsingItem(mc.player);
        }
        eating = false;
    }

    Mob threat() {
        return guard.scan.nearest();
    }

    boolean defend(Mob mob, BlockPos home, boolean retreating, boolean low) {
        if (eating) release();
        return guard.defend(mob, home, retreating, low);
    }
}

package com.example.orepilot.client;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraftforge.common.ToolActions;

final class DefenseGear {
    private final Minecraft mc;
    private int reequip, armorAt;
    private final MaterialOrder order;

    DefenseGear(Minecraft mc, MaterialOrder order) {
        this.mc = mc;
        this.order = order;
    }

    private boolean committed(ItemStack stack) {
        if (DepotBook.carrying(stack)) return true;
        if (order == null || !RecipeCatalog.basic(stack)) return false;
        String id = RecipeCatalog.id(stack);
        return order.reserved.containsKey(id) || order.required.containsKey(id);
    }

    static boolean usable(ItemStack stack) {
        return !stack.isEmpty()
                && (!stack.isDamageableItem() || stack.getMaxDamage() - stack.getDamageValue() > 1);
    }

    static boolean shield(ItemStack item) {
        return usable(item) && item.canPerformAction(ToolActions.SHIELD_BLOCK);
    }

    boolean hasShield() {
        var item = mc.player.getOffhandItem();
        return shield(item) && !mc.player.getCooldowns().isOnCooldown(item.getItem());
    }

    /** An empty offhand is available. Never swap away a totem or another player choice. */
    boolean prepareShield(int clock) {
        var p = mc.player;
        if (!p.getOffhandItem().isEmpty()
                || clock < reequip
                || p.containerMenu != p.inventoryMenu
                || p.isUsingItem()
                || !p.inventoryMenu.getCarried().isEmpty()) return false;
        reequip = clock + 20;
        for (var slot : p.inventoryMenu.slots) {
            if (slot.container != p.getInventory()
                    || slot.getContainerSlot() >= 36
                    || !shield(slot.getItem())
                    || committed(slot.getItem())) continue;
            mc.gameMode.handleInventoryMouseClick(
                    p.inventoryMenu.containerId, slot.index, 40, ClickType.SWAP, p);
            return true;
        }
        return false;
    }

    boolean wearArmor(int clock) {
        var p = mc.player;
        if (clock < armorAt
                || p.containerMenu != p.inventoryMenu
                || !p.inventoryMenu.getCarried().isEmpty()
                || p.isUsingItem()) return false;
        armorAt = clock + 25;
        int index = -1;
        double rating = 0;
        for (var slot : p.inventoryMenu.slots) {
            if (slot.container != p.getInventory()
                    || slot.getContainerSlot() >= 36
                    || !slot.mayPickup(p)) continue;
            var stack = slot.getItem();
            if (!(stack.getItem() instanceof ArmorItem item)
                    || !usable(stack)
                    || committed(stack)
                    || EnchantmentHelper.hasBindingCurse(stack)
                    || stack.hasCustomHoverName()
                    || !p.getItemBySlot(item.getEquipmentSlot()).isEmpty()) continue;
            double strength = item.getDefense() + item.getToughness() / 3.0;
            if (strength > rating) {
                index = slot.index;
                rating = strength;
            }
        }
        if (index < 0) return false;
        InventoryManager.quickMove(mc, p, p.inventoryMenu, index);
        armorAt = clock + 6;
        return true;
    }

    ItemStack melee(Mob target, boolean bystanders, boolean group) {
        ItemStack best = ItemStack.EMPTY;
        double maximum = 0;
        for (var stack : mc.player.getInventory().items) {
            if (!usable(stack) || committed(stack)) continue;
            boolean sweep =
                    stack.canPerformAction(ToolActions.SWORD_SWEEP)
                            || stack.getItem() instanceof SwordItem;
            if (sweep && bystanders) continue;
            if (!sweep
                    && !stack.canPerformAction(ToolActions.AXE_DIG)
                    && !(stack.getItem() instanceof TridentItem)) continue;
            var attributes = stack.getAttributeModifiers(EquipmentSlot.MAINHAND);
            double damage = 1 + EnchantmentHelper.getDamageBonus(stack, target.getMobType());
            for (var delta : attributes.get(Attributes.ATTACK_DAMAGE)) damage += delta.getAmount();
            double speed = 4;
            for (var delta : attributes.get(Attributes.ATTACK_SPEED)) speed += delta.getAmount();
            double score = damage * Math.min(2.5, Math.max(0.4, speed));
            if (damage >= target.getHealth()) score += 5;
            if (sweep && group) score += 6;
            if (stack == mc.player.getMainHandItem()) score += 0.15;
            if (score > maximum) {
                best = stack;
                maximum = score;
            }
        }
        return best;
    }

    ItemStack bow() {
        var p = mc.player;
        // Basic arrows only. Do not spend tipped or spectral arrows without consent.
        for (var stack : p.getInventory().items) {
            if (usable(stack)
                    && stack.is(Items.BOW)
                    && !committed(stack)
                    && p.getProjectile(stack).is(Items.ARROW)
                    && !committed(p.getProjectile(stack))) return stack;
        }
        return ItemStack.EMPTY;
    }

    boolean select(ItemStack item) {
        return !item.isEmpty() && InventoryManager.select(mc, s -> s == item);
    }
}

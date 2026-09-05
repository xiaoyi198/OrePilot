package com.example.orepilot.client;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/**
 * Storage access boundary used by the automation state machine.
 *
 * Implementations may add mod-specific behavior without changing task logic.
 */
public interface StorageProvider {
    List<BlockPos> scanStorage(ClientLevel level, BlockPos center);

    Optional<BlockPos> findAvailableStorage(ClientLevel level, LocalPlayer player,
                                            BlockPos center, Set<BlockPos> excluded);

    Optional<BlockPos> findNearestStorage(ClientLevel level, BlockPos center, int radius);

    Optional<BlockPos> findPlacement(ClientLevel level, BlockPos center);

    boolean canAccept(ClientLevel level, BlockPos position, ItemStack incoming);

    boolean isFull(ClientLevel level, LocalPlayer player, BlockPos position);

    Optional<BlockHitResult> openContainerHit(ClientLevel level, LocalPlayer player, BlockPos position);

    OptionalInt nextTransferSlot(AbstractContainerMenu menu, LocalPlayer player);

    void transferNext(Minecraft minecraft, LocalPlayer player, AbstractContainerMenu menu, int slot);

    StorageManager.StorageSummary summarizeStorage(ClientLevel level, LocalPlayer player, BlockPos center);
}

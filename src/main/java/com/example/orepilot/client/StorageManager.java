package com.example.orepilot.client;

import com.example.orepilot.config.OrePilotConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Client-side view of the configured warehouse area.
 *
 * The server remains authoritative: this class only selects a likely target.
 * The normal chest menu interaction still confirms the actual transfer.
 */
public final class StorageManager implements StorageProvider {
    @Override
    public List<BlockPos> scanStorage(ClientLevel level, BlockPos center) {
        return findChests(level, center);
    }

    @Override
    public Optional<BlockPos> findAvailableStorage(ClientLevel level, LocalPlayer player,
                                                   BlockPos center, Set<BlockPos> excluded) {
        return findChestWithRoom(level, player, center, excluded);
    }

    @Override
    public Optional<BlockPos> findNearestStorage(ClientLevel level, BlockPos center, int radius) {
        return findNearestChest(level, center, radius);
    }

    @Override
    public StorageSummary summarizeStorage(ClientLevel level, LocalPlayer player, BlockPos center) {
        return StorageManager.summarize(level, player, center);
    }

    @Override
    public Optional<BlockPos> findPlacement(ClientLevel level, BlockPos center) {
        return findPlacementTarget(level, center);
    }

    @Override
    public boolean canAccept(ClientLevel level, BlockPos position, ItemStack incoming) {
        for (BlockPos part : chestParts(level, position)) {
            if (level.getBlockEntity(part) instanceof Container container
                    && canAccept(container, incoming)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean isFull(ClientLevel level, LocalPlayer player, BlockPos position) {
        return !hasRoomForAnyDeposit(level, player, position);
    }

    @Override
    public Optional<BlockHitResult> openContainerHit(ClientLevel level, LocalPlayer player,
                                                       BlockPos position) {
        if (!isStorageBlock(level, position)) {
            return Optional.empty();
        }
        Vec3 center = Vec3.atCenterOf(position);
        Vec3 delta = player.getEyePosition().subtract(center);
        Direction face;
        if (Math.abs(delta.x) >= Math.abs(delta.z) && Math.abs(delta.x) >= Math.abs(delta.y)) {
            face = delta.x >= 0.0D ? Direction.EAST : Direction.WEST;
        } else if (Math.abs(delta.z) >= Math.abs(delta.y)) {
            face = delta.z >= 0.0D ? Direction.SOUTH : Direction.NORTH;
        } else {
            face = delta.y >= 0.0D ? Direction.UP : Direction.DOWN;
        }
        Vec3 hitPosition = center.add(
                face.getStepX() * 0.49D,
                face.getStepY() * 0.49D,
                face.getStepZ() * 0.49D
        );
        return Optional.of(new BlockHitResult(hitPosition, face, position, false));
    }

    @Override
    public java.util.OptionalInt nextTransferSlot(AbstractContainerMenu menu, LocalPlayer player) {
        return InventoryManager.nextDepositableMenuSlot(menu, player);
    }

    @Override
    public void transferNext(Minecraft minecraft, LocalPlayer player,
                             AbstractContainerMenu menu, int slot) {
        InventoryManager.quickMove(minecraft, player, menu, slot);
    }

    public static List<BlockPos> findChests(ClientLevel level, BlockPos center) {
        int radius = OrePilotConfig.STORAGE_SCAN_RADIUS.get();
        List<BlockPos> result = new ArrayList<>();
        Set<Long> seen = new HashSet<>();
        int verticalRadius = Math.min(radius, 8);
        for (BlockPos position : BlockPos.betweenClosed(
                center.offset(-radius, -verticalRadius, -radius),
                center.offset(radius, verticalRadius, radius)
        )) {
            BlockPos candidate = position.immutable();
            if (!level.hasChunkAt(candidate)
                    || !isStorageBlock(level, candidate)
                    || !isPrimaryStorage(level, candidate)
                    || !seen.add(candidate.asLong())) {
                continue;
            }
            result.add(candidate);
        }
        result.sort(Comparator.comparingDouble(position -> position.distSqr(center)));
        return result;
    }

    public static Optional<BlockPos> findChestWithRoom(ClientLevel level, LocalPlayer player, BlockPos center,
                                                        Set<BlockPos> excluded) {
        return findChests(level, center).stream()
                .filter(position -> !excluded.contains(position))
                .filter(position -> hasRoomForAnyDeposit(level, player, position))
                .findFirst();
    }

    public static Optional<BlockPos> findNearestChest(ClientLevel level, BlockPos center, int radius) {
        return findChests(level, center).stream()
                .filter(position -> position.distSqr(center) <= radius * radius)
                .findFirst();
    }

    public static Optional<BlockPos> findNearestCraftingTable(ClientLevel level, BlockPos center, int radius) {
        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos position : BlockPos.betweenClosed(
                center.offset(-radius, -2, -radius),
                center.offset(radius, 2, radius)
        )) {
            BlockPos candidate = position.immutable();
            if (level.hasChunkAt(candidate) && level.getBlockState(candidate).is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE)) {
                candidates.add(candidate);
            }
        }
        candidates.sort(Comparator.comparingDouble(position -> position.distSqr(center)));
        return candidates.stream().findFirst();
    }

    public static boolean hasRoomForAnyDeposit(ClientLevel level, LocalPlayer player, BlockPos chestPosition) {
        for (BlockPos part : chestParts(level, chestPosition)) {
            if (!(level.getBlockEntity(part) instanceof Container container)) {
                continue;
            }
            for (ItemStack stack : player.getInventory().items) {
                if (stack.isEmpty() || InventoryManager.isProtected(stack)) {
                    continue;
                }
                if (canAccept(container, stack)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isStorageBlock(ClientLevel level, BlockPos position) {
        if (!(level.getBlockEntity(position) instanceof Container)) {
            return false;
        }
        if (level.getBlockState(position).getBlock() instanceof ChestBlock
                || level.getBlockState(position).getBlock() == net.minecraft.world.level.block.Blocks.BARREL
                || level.getBlockState(position).getBlock() == net.minecraft.world.level.block.Blocks.SHULKER_BOX) {
            return true;
        }
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(level.getBlockState(position).getBlock());
        if (id == null) {
            return false;
        }
        String path = id.getPath().toLowerCase(java.util.Locale.ROOT);
        return path.contains("chest") || path.contains("barrel") || path.contains("shulker")
                || path.contains("crate") || path.contains("drawer") || path.contains("storage")
                || path.contains("vault");
    }

    public static Optional<BlockPos> findPlacementTarget(ClientLevel level, BlockPos center) {
        int radius = OrePilotConfig.STORAGE_SCAN_RADIUS.get();
        List<BlockPos> candidates = new ArrayList<>();
        int verticalRadius = Math.min(radius, 8);
        for (BlockPos position : BlockPos.betweenClosed(
                center.offset(-radius, -verticalRadius, -radius),
                center.offset(radius, verticalRadius, radius)
        )) {
            BlockPos candidate = position.immutable();
            if (level.getBlockState(candidate).canBeReplaced()
                    && level.getBlockState(candidate).getFluidState().isEmpty()
                    && hasSturdySupport(level, candidate)) {
                candidates.add(candidate);
            }
        }
        candidates.sort(Comparator
                .comparingInt((BlockPos position) -> position.equals(center) ? 0 : 1)
                .thenComparingDouble(position -> position.distSqr(center)));
        return candidates.stream().findFirst();
    }

    public static StorageSummary summarize(ClientLevel level, LocalPlayer player, BlockPos center) {
        List<BlockPos> chests = findChests(level, center);
        int usable = 0;
        for (BlockPos chest : chests) {
            if (hasRoomForAnyDeposit(level, player, chest)) {
                usable++;
            }
        }
        return new StorageSummary(chests.size(), usable);
    }

    private static boolean canAccept(Container container, ItemStack incoming) {
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (!container.canPlaceItem(slot, incoming)) {
                continue;
            }
            ItemStack existing = container.getItem(slot);
            if (existing.isEmpty()) {
                return true;
            }
            if (ItemStack.isSameItemSameTags(existing, incoming)
                    && existing.getCount() < Math.min(existing.getMaxStackSize(), container.getMaxStackSize())) {
                return true;
            }
        }
        return false;
    }

    private static List<BlockPos> chestParts(ClientLevel level, BlockPos chestPosition) {
        List<BlockPos> parts = new ArrayList<>();
        parts.add(chestPosition);
        if (!(level.getBlockState(chestPosition).getBlock() instanceof ChestBlock)) {
            return parts;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos adjacent = chestPosition.relative(direction);
            if (level.getBlockState(adjacent).getBlock() instanceof ChestBlock) {
                parts.add(adjacent);
            }
        }
        return parts;
    }

    private static boolean isPrimaryStorage(ClientLevel level, BlockPos position) {
        if (!(level.getBlockState(position).getBlock() instanceof ChestBlock)) {
            return true;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos adjacent = position.relative(direction);
            if (level.getBlockState(adjacent).getBlock() instanceof ChestBlock
                    && adjacent.asLong() < position.asLong()) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasSturdySupport(ClientLevel level, BlockPos position) {
        for (Direction face : Direction.values()) {
            BlockPos support = position.relative(face.getOpposite());
            if (level.getBlockState(support).isFaceSturdy(level, support, face)) {
                return true;
            }
        }
        return false;
    }

    public StorageManager() {
    }

    public record StorageSummary(int chestCount, int usableChestCount) {
    }
}

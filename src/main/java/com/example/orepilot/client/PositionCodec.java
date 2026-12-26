package com.example.orepilot.client;

import net.minecraft.ResourceLocationException;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.Optional;

public final class PositionCodec {
    public static String encode(Level level, BlockPos position) {
        ResourceLocation dimension = level.dimension().location();
        return dimension.getNamespace()
                + ":"
                + dimension.getPath()
                + "@"
                + position.getX()
                + ","
                + position.getY()
                + ","
                + position.getZ();
    }

    public static Optional<WorldPosition> decode(String value) {
        if (value == null || value.isBlank()) {
            return Optional.empty();
        }
        String[] dimensionAndPosition = value.split("@", -1);
        if (dimensionAndPosition.length != 2) {
            return Optional.empty();
        }
        String[] resource = dimensionAndPosition[0].split(":", -1);
        String[] coordinates = dimensionAndPosition[1].split(",", -1);
        if (resource.length != 2 || coordinates.length != 3) {
            return Optional.empty();
        }
        try {
            ResourceLocation dimension = ResourceLocation.tryParse(dimensionAndPosition[0]);
            if (dimension == null || resource[0].isEmpty() || resource[1].isEmpty())
                return Optional.empty();
            BlockPos position =
                    new BlockPos(
                            Integer.parseInt(coordinates[0]),
                            Integer.parseInt(coordinates[1]),
                            Integer.parseInt(coordinates[2]));
            return Optional.of(new WorldPosition(dimension, position));
        } catch (NumberFormatException | ResourceLocationException invalidValue) {
            return Optional.empty();
        }
    }

    private PositionCodec() {}
}

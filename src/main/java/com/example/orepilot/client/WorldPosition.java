package com.example.orepilot.client;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

public record WorldPosition(ResourceLocation dimension, BlockPos blockPos) {
    public boolean isIn(Level level) {
        return level.dimension().location().equals(dimension);
    }
}

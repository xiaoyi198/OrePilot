package com.example.orepilot.client;

import com.example.orepilot.config.MiningProfile;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

final class Targets {
    static Optional<ResourceLocation> id(String raw) {
        if (raw == null || raw.isBlank()) return Optional.empty();
        String text = raw.trim().toLowerCase(Locale.ROOT);
        if (text.startsWith(":") || text.endsWith(":")) return Optional.empty();
        return Optional.ofNullable(ResourceLocation.tryParse(text));
    }

    static Optional<String> normalize(String text) {
        boolean tag = text.trim().startsWith("#");
        return id(tag ? text.trim().substring(1) : text)
                .filter(
                        key ->
                                tag
                                        ? ForgeRegistries.BLOCKS
                                                .tags()
                                                .isKnownTagName(
                                                        TagKey.create(Registries.BLOCK, key))
                                        : ForgeRegistries.BLOCKS.containsKey(key)
                                                && ForgeRegistries.BLOCKS.getValue(key)
                                                        != Blocks.AIR)
                .map(key -> (tag ? "#" : "") + key);
    }

    static Set<Block> resolve(MiningProfile profile) {
        Set<Block> targets = expand(profile.oreTargets);
        targets.removeAll(expand(profile.oreBlacklist));
        targets.removeIf(
                block ->
                        block.defaultBlockState().isAir()
                                || block.defaultBlockState().hasBlockEntity()
                                || !block.defaultBlockState().getFluidState().isEmpty());
        if (targets.isEmpty()) throw TaskFailure.pause("targets");
        return targets;
    }

    static Set<Block> expand(List<String> entries) {
        Set<Block> result = new HashSet<>();
        for (String entry : entries) {
            if (entry.startsWith("#")) {
                id(entry.substring(1))
                        .ifPresent(
                                key ->
                                        ForgeRegistries.BLOCKS
                                                .tags()
                                                .getTag(TagKey.create(Registries.BLOCK, key))
                                                .forEach(result::add));
            } else {
                id(entry)
                        .filter(ForgeRegistries.BLOCKS::containsKey)
                        .ifPresent(key -> result.add(ForgeRegistries.BLOCKS.getValue(key)));
            }
        }
        return result;
    }

    private Targets() {}
}

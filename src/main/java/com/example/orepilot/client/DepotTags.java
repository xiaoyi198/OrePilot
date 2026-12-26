package com.example.orepilot.client;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraftforge.registries.ForgeRegistries;

final class DepotTags {
    static boolean contains(String zone, String id) {
        var tag = Targets.id(zone.substring(1)).orElse(null);
        var item =
                Targets.id(id)
                        .filter(ForgeRegistries.ITEMS::containsKey)
                        .map(ForgeRegistries.ITEMS::getValue);
        return tag != null
                && item.isPresent()
                && ForgeRegistries.ITEMS
                        .tags()
                        .getTag(TagKey.create(Registries.ITEM, tag))
                        .contains(item.get());
    }

    private DepotTags() {}
}

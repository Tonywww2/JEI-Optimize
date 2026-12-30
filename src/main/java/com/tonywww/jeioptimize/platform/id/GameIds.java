package com.tonywww.jeioptimize.platform.id;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;

/** Translate registry names and parsed tags at the version boundary. */
public final class GameIds {
    private GameIds() {}

    /** Reflective mod constructors expect the original ID object, including its equality semantics. */
    public static Class<?> type() {
        return ResourceLocation.class;
    }

    public static String path(Object id) {
        return ResourceLocation.class.cast(id).getPath();
    }

    public static String creativeTab(CreativeModeTab tab) {
        ResourceLocation key = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab);
        return key == null ? null : key.toString();
    }

    public static String item(Item item) {
        ResourceLocation key = BuiltInRegistries.ITEM.getKey(item);
        return key == null ? item.toString() : key.toString();
    }

    public static String tagId(TagKey<Item> tag) {
        return tag.location().toString();
    }

    public static TagKey<Item> itemTag(String entry) {
        ResourceLocation id = ResourceLocation.tryParse(entry);
        return id == null ? null : TagKey.create(Registries.ITEM, id);
    }
}

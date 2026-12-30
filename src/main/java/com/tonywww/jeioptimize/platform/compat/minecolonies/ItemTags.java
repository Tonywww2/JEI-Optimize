package com.tonywww.jeioptimize.platform.compat.minecolonies;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

import java.util.function.BiPredicate;

/** Adapt the two registry tag representations without expanding unrelated entries. */
public final class ItemTags {
    private ItemTags() {}

    public static boolean nonePopulated(BiPredicate<String, String> matches) {
        return BuiltInRegistries.ITEM.getTags().noneMatch(tag -> {
            //? if >=26.1 {
            /*ResourceLocation id = tag.key().location();
            return matches.test(id.getNamespace(), id.getPath()) && tag.iterator().hasNext();
            *///?} else {
            ResourceLocation id = tag.getFirst().location();
            return matches.test(id.getNamespace(), id.getPath()) && tag.getSecond().iterator().hasNext();
            //?}
        });
    }
}

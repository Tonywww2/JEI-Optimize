package com.tonywww.jeioptimize.compat.tconstruct;

import com.tonywww.jeioptimize.content.ingredients.ContentListFilter;
import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.config.JeiOptFeatureFlags;
import com.tonywww.jeioptimize.platform.id.GameIds;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class TinkersIngredientPrefilter {
    static final List<String> DEFAULT_TAGS = List.of("tconstruct:modifiable", "tconstruct:parts");

    private TinkersIngredientPrefilter() {
    }

    public static List<ItemStack> apply(List<ItemStack> stacks) {
        if (!JeiOptFeatureFlags.prefilterTinkersIngredients() || stacks == null || stacks.isEmpty()) {
            return stacks;
        }

        try {
            List<TagKey<Item>> tags = parseTags(JeiOptFeatureFlags.tinkersIngredientFilterAdditionalTags());
            List<ItemStack> kept = ContentListFilter.withoutMatches(stacks, stack -> matchesAnyTag(stack, tags));
            if (kept == stacks) {
                return stacks;
            }
            ModInfo.LOGGER.warn(
                "JEI Optimize prefiltered {} Tinkers item stack variants from JEI's global ingredient list using tags {}",
                stacks.size() - kept.size(),
                tags.stream().map(GameIds::tagId).toList()
            );
            return List.copyOf(kept);
        } catch (RuntimeException | LinkageError e) {
            ModInfo.LOGGER.warn(
                "JEI Optimize could not apply the Tinkers ingredient prefilter; preserving JEI's original item list",
                e
            );
            return stacks;
        }
    }

    static List<TagKey<Item>> parseTags(String additionalTags) {
        List<TagKey<Item>> tags = new ArrayList<>();
        for (String entry : configuredTagIds(additionalTags)) {
            TagKey<Item> tag = GameIds.itemTag(entry);
            if (tag == null) {
                ModInfo.LOGGER.warn("JEI Optimize ignored invalid Tinkers ingredient filter tag '{}'", entry);
                continue;
            }
            tags.add(tag);
        }
        return List.copyOf(tags);
    }

    public static List<String> configuredTagIds(String additionalTags) {
        Set<String> entries = new LinkedHashSet<>(DEFAULT_TAGS);
        if (additionalTags != null && !additionalTags.isBlank()) {
            for (String entry : additionalTags.split(",")) {
                String normalized = entry.trim().toLowerCase(Locale.ROOT);
                if (normalized.startsWith("#")) {
                    normalized = normalized.substring(1);
                }
                if (!normalized.isEmpty()) {
                    entries.add(normalized);
                }
            }
        }
        return List.copyOf(entries);
    }

    private static boolean matchesAnyTag(ItemStack stack, List<TagKey<Item>> tags) {
        for (TagKey<Item> tag : tags) {
            if (stack.is(tag)) {
                return true;
            }
        }
        return false;
    }
}
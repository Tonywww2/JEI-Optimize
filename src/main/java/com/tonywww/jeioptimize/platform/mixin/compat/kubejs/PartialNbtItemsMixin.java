package com.tonywww.jeioptimize.platform.mixin.compat.kubejs;

import com.tonywww.jeioptimize.platform.compat.kubejs.KubeJsHideIndex;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Set;

@Pseudo
@Mixin(targets = "net.minecraftforge.common.crafting.PartialNBTIngredient", remap = false)
public abstract class PartialNbtItemsMixin implements KubeJsHideIndex.PartialItems {
    @Shadow @Final private Set<Item> items;

    @Override
    public Item jet$partialItem() {
        return items.size() == 1 ? items.iterator().next() : null;
    }
}

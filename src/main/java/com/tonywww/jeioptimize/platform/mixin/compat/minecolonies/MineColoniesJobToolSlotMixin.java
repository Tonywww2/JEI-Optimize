package com.tonywww.jeioptimize.platform.mixin.compat.minecolonies;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.tonywww.jeioptimize.compat.minecolonies.client.MineColoniesJobTools;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

@Pseudo
@Mixin(targets = "com.minecolonies.core.compatibility.jei.JobBasedRecipeCategory", remap = false)
public abstract class MineColoniesJobToolSlotMixin {
    @Unique
    private static final String TOOL_SLOT = "addToolSlot(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;"
        + "Lcom/minecolonies/api/equipment/registry/EquipmentTypeEntry;IIZ)V";

    @Inject(method = TOOL_SLOT, at = @At("HEAD"), require = 1)
    private void jeiopt$captureTool(IRecipeLayoutBuilder layout, @Coerce Object type, int x, int y, boolean background,
        CallbackInfo callback, @Share("tool") LocalRef<Object> tool) {
        tool.set(type);
    }

    @ModifyExpressionValue(method = TOOL_SLOT, at = @At(value = "INVOKE",
        target = "Lcom/minecolonies/api/compatibility/ICompatibilityManager;getListOfAllItems()Ljava/util/List;"),
        require = 1, allow = 1)
    private List<ItemStack> jeiopt$captureItems(List<ItemStack> items, @Share("source") LocalRef<List<ItemStack>> source) {
        source.set(items);
        return items;
    }

    @WrapOperation(method = TOOL_SLOT, at = @At(value = "INVOKE",
        target = "Ljava/util/stream/Stream;filter(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;"),
        require = 1, allow = 1)
    private Stream<ItemStack> jeiopt$filterTools(Stream<ItemStack> stream, Predicate<ItemStack> check,
        Operation<Stream<ItemStack>> original, @Share("tool") LocalRef<Object> tool,
        @Share("source") LocalRef<List<ItemStack>> source) {
        Predicate<ItemStack> filter = stream.isParallel() ? check
            : MineColoniesJobTools.filter(this, tool.get(), source.get(), check);
        return original.call(stream, filter);
    }
}

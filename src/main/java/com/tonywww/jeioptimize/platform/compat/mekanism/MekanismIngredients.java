package com.tonywww.jeioptimize.platform.compat.mekanism;

import com.tonywww.jeioptimize.platform.recipe.CachedRecipeGetter;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
//? if forge {
import net.minecraftforge.fluids.FluidStack;
//?} else {
/*import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
*///?}

/** Reads the active loader's ingredient and fluid types without linking an optional Mekanism class. */
public final class MekanismIngredients {
    //? if forge {
    private static final CachedRecipeGetter RAW_INPUT = new CachedRecipeGetter("getInputRaw");
    private static final CachedRecipeGetter RAW_AMOUNT = new CachedRecipeGetter("getAmountRaw");
    //?} else {
    /*private static final CachedRecipeGetter SIZED_INPUT = new CachedRecipeGetter("ingredient");
    *///?}

    private MekanismIngredients() {}

    public static boolean isPlainUnit(Object input) throws ReflectiveOperationException {
        //? if forge {
        return RAW_INPUT.read(input) instanceof Ingredient raw && raw.getClass() == Ingredient.class
            && Integer.valueOf(1).equals(RAW_AMOUNT.read(input));
        //?} else {
        /*return SIZED_INPUT.read(input) instanceof SizedIngredient sized
            && sized.count() == 1 && !sized.ingredient().isCustom();
        *///?}
    }

    public static boolean hasMetadata(ItemStack stack) {
        //? if forge {
        return stack.hasTag();
        //?} else {
        /*return !stack.getComponentsPatch().isEmpty();
        *///?}
    }

    public static boolean nonEmptyFluid(Object value) {
        return value instanceof FluidStack stack && !stack.isEmpty();
    }

    public static OutputKey outputKey(Object value) {
        FluidStack output = (FluidStack) value;
        //? if forge {
        Object metadata = output.getTag();
        //?} else {
        /*Object metadata = output.getComponentsPatch();
        *///?}
        return new OutputKey(output.getClass(), output.getFluid(), output.getAmount(), metadata);
    }

    public record OutputKey(Class<?> type, Object fluid, int amount, Object metadata) {
        public OutputKey {
            java.util.Objects.requireNonNull(type);
        }
    }
}

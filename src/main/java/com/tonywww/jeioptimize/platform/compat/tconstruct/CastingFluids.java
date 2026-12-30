package com.tonywww.jeioptimize.platform.compat.tconstruct;

import com.tonywww.jeioptimize.platform.recipe.JeiIngredientUid;
import mezz.jei.api.ingredients.IIngredientHelper;
import mezz.jei.api.ingredients.IIngredientType;
import mezz.jei.api.runtime.IIngredientManager;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Resolve the optional Forge fluid ABI only for a supported casting display recipe. */
public final class CastingFluids {
    private final IIngredientHelper<Object> helper;
    private final Class<?> fluidType;
    private final Method amount;
    private final Method tag;

    private CastingFluids(IIngredientHelper<Object> helper, Class<?> fluidType) throws NoSuchMethodException {
        this.helper = helper;
        this.fluidType = fluidType;
        amount = fluidType.getMethod("getAmount");
        tag = fluidType.getMethod("getTag");
    }

    public static CastingFluids resolve(IIngredientManager manager, ClassLoader loader) throws ReflectiveOperationException {
        return new CastingFluids(fluidHelper(manager, loader),
            Class.forName("net.minecraftforge.fluids.FluidStack", false, loader));
    }

    public void validate(Object fluid) throws ReflectiveOperationException {
        if (!fluidType.isInstance(fluid)) {
            throw new ReflectiveOperationException("Tinkers display recipe contains an invalid FluidStack");
        }
    }

    public Object uid(Object fluid) {
        return JeiIngredientUid.recipe(helper, fluid);
    }

    public int amount(Object fluid) throws ReflectiveOperationException {
        return ((Number) amount.invoke(fluid)).intValue();
    }

    public String tag(Object fluid) throws ReflectiveOperationException {
        return String.valueOf(tag.invoke(fluid));
    }

    @SuppressWarnings("unchecked")
    private static IIngredientHelper<Object> fluidHelper(
        IIngredientManager ingredientManager,
        ClassLoader classLoader
    ) throws ReflectiveOperationException {
        Class<?> forgeTypes = Class.forName("mezz.jei.api.forge.ForgeTypes", false, classLoader);
        Field field = forgeTypes.getField("FLUID_STACK");
        Object value = field.get(null);
        if (!(value instanceof IIngredientType<?> ingredientType)) {
            throw new ReflectiveOperationException("ForgeTypes.FLUID_STACK is not an ingredient type");
        }
        return ingredientManager.getIngredientHelper((IIngredientType<Object>) ingredientType);
    }
}

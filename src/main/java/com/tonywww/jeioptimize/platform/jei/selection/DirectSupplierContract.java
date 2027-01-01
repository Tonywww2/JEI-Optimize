package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;

import java.util.function.Function;

/** A different display factory, default extension, or category implementation needs a fresh review. */
public final class DirectSupplierContract {
    private static final String MC = "net/minecraft/world/item/crafting/";
    private static final String VANILLA = "mezz/jei/library/plugins/vanilla/";
    private static final String API = "mezz/jei/api/";
    private static final String HOLDER = "L" + MC + "RecipeHolder;";
    private static final String DISPLAY = "L" + MC + "display/RecipeDisplay;";
    private static final String LAYOUT = "L" + API + "gui/builder/IRecipeLayoutBuilder;";
    private static final String FOCUS = "L" + API + "recipe/IFocusGroup;";
    private static final String EXTENSION = API + "recipe/category/extensions/vanilla/crafting/ICraftingCategoryExtension";
    private static final String GRID = "L" + API + "gui/ingredient/ICraftingGridHelper;";
    private static final String EXT = "(" + HOLDER + LAYOUT + GRID + FOCUS + ")V";
    public static final String SET = "setRecipe(" + LAYOUT + HOLDER + FOCUS + ")V";
    public static final String FILL = "L" + EXTENSION + ";setRecipe" + EXT;
    public static final String SUPPLIER = RecipeTraceContract.MODERN_HELPER;
    public static final String LAYOUT_CALL = "L" + API + "recipe/category/IRecipeCategory;setRecipe("
        + LAYOUT + "Ljava/lang/Object;" + FOCUS + ")V";

    private DirectSupplierContract() {}

    static boolean craft(Function<String, ClassNode> resolve) {
        var extension = read(resolve, VANILLA + "crafting/CraftingCategoryExtension");
        var category = read(resolve, VANILLA + "crafting/CraftingRecipeCategory");
        var shaped = read(resolve, MC + "ShapedRecipe");
        var shapeless = read(resolve, MC + "ShapelessRecipe");
        return extension != null && extension.methods.stream().noneMatch(m -> m.name.equals("setRecipe"))
            && calls(category, "setRecipe", SET.substring("setRecipe".length()), "getRecipeExtension", "setRecipe")
            && calls(read(resolve, EXTENSION), "setRecipe", EXT, "value", "display", "getFirst", "result",
                "createAndSetOutputs", "getIngredients", "getWidth", "getHeight", "createAndSetIngredientsFromDisplays")
            && calls(extension, "getFirstDisplay", "(" + HOLDER + ")" + DISPLAY, "value", "display", "isEmpty", "getFirst")
            && calls(extension, "getWidth", "(" + HOLDER + ")I", "getFirstDisplay", "width")
            && calls(extension, "getHeight", "(" + HOLDER + ")I", "getFirstDisplay", "height")
            && calls(extension, "getIngredients", "(" + HOLDER + ")Ljava/util/List;", "getFirstDisplay", "of", "getIngredients")
            && calls(extension, "getIngredients", "(" + DISPLAY + ")Ljava/util/List;", "ingredients", "ingredients", "of")
            && calls(shaped, "getIngredients", "()Ljava/util/List;", "ingredients")
            && calls(shaped, "display", "()Ljava/util/List;", "width", "height", "ingredients", "stream", "map", "toList",
                "<init>", "<init>", "<init>", "of")
            && calls(shapeless, "display", "()Ljava/util/List;", "stream", "map", "toList", "<init>", "<init>", "<init>", "of")
            && standardMapper(shaped, "display", MC + "ShapedRecipe", "lambda$display$0")
            && calls(shaped, "lambda$display$0", "(Ljava/util/Optional;)L" + MC + "display/SlotDisplay;", "map", "orElse")
            && standardMapper(shaped, "lambda$display$0", MC + "Ingredient", "display")
            && standardMapper(shapeless, "display", MC + "Ingredient", "display")
            && field(shapeless, "ingredients", "Ljava/util/List;");
    }

    static boolean cooking(Function<String, ClassNode> resolve) {
        var category = read(resolve, VANILLA + "cooking/AbstractCookingCategory");
        var recipe = read(resolve, MC + "AbstractCookingRecipe");
        var slot = read(resolve, "mezz/jei/library/gui/recipes/supplier/builder/IngredientSlotBuilder");
        var helper = read(resolve, "mezz/jei/library/util/IngredientSupplierHelper");
        if (helper == null || helper.methods.stream().noneMatch(m -> (m.name + m.desc).equals(SUPPLIER))
            || !RecipeTraceContract.cost("$Layout", helper, false, true)) return false;
        if (!calls(category, "setRecipe", SET.substring("setRecipe".length()), "value", "display", "getFirst", "fuel", "create",
            "getWidth", "output", "addInputSlot", "setStandardSlotBackground", "ingredient", "add", "isSpecific",
            "addSlot", "setStandardSlotBackground", "input", "add", "addOutputSlot", "setOutputSlotBackground",
            "result", "add", "output", "addOutputSlot", "setOutputSlotBackground", "output", "add")) return false;
        if (!calls(recipe, "display", "()Ljava/util/List;", "input", "display", "result", "<init>", "furnaceIcon",
            "<init>", "<init>", "of") || !field(read(resolve, MC + "SingleItemRecipe"), "result",
                "Lnet/minecraft/world/item/ItemStackTemplate;")) return false;
        if (!identity(slot, "setStandardSlotBackground") || !identity(slot, "setOutputSlotBackground")) return false;
        for (var method : recipe.methods) {
            if (!method.name.equals("display")) continue;
            for (var op : method.instructions) {
                if (op instanceof FieldInsnNode f && f.getOpcode() == Opcodes.GETSTATIC && f.name.equals("INSTANCE")
                    && f.owner.equals(MC + "display/SlotDisplay$AnyFuel")) return true;
            }
        }
        return false;
    }

    private static boolean standardMapper(ClassNode recipe, String methodName, String owner, String expected) {
        int found = 0;
        for (var method : recipe.methods) {
            if (!method.name.equals(methodName)) continue;
            for (var op : method.instructions) {
                if (op instanceof InvokeDynamicInsnNode fn) {
                    if (fn.bsmArgs.length < 2 || !(fn.bsmArgs[1] instanceof org.objectweb.asm.Handle handle)
                        || !handle.getName().equals(expected) || !handle.getOwner().equals(owner)) return false;
                    found++;
                }
            }
        }
        return found == 1;
    }

    private static boolean identity(ClassNode owner, String name) {
        if (owner == null) return false;
        for (var method : owner.methods) {
            if (!method.name.equals(name)) continue;
            int step = 0;
            for (var op : method.instructions) {
                if (op.getOpcode() < 0) continue;
                if (step == 0 && op.getOpcode() == Opcodes.ALOAD || step == 1 && op.getOpcode() == Opcodes.ARETURN) step++;
                else return false;
            }
            return step == 2;
        }
        return false;
    }

    private static boolean calls(ClassNode owner, String name, String desc, String... calls) {
        return owner != null && RecipeCollectionContract.calls(owner, name, desc, calls);
    }

    private static boolean field(ClassNode owner, String name, String descriptor) {
        return owner != null && owner.fields.stream().anyMatch(f -> f.name.equals(name) && f.desc.equals(descriptor)
            && (f.access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) == Opcodes.ACC_FINAL);
    }

    private static ClassNode read(Function<String, ClassNode> resolve, String name) {
        return resolve.apply(name.replace('/', '.'));
    }
}

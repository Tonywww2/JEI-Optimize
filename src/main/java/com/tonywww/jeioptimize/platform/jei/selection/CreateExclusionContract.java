package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;

/** Narrow only Create's local first-input exclusion loops. Other builders keep their own iteration. */
final class CreateExclusionContract {
    private static final String OWNER = "com/simibubi/create/compat/jei/CreateJEI";
    private static final String CRAFTING = "net/minecraft/world/item/crafting/";
    private static final String RECIPE = "L" + CRAFTING + "Recipe;";
    private static final String LIST = "Ljava/util/List;";
    private static final String SUPPLIER = "Ljava/util/function/Supplier;";
    private static final String MATCH = "(" + RECIPE + RECIPE + ")Z";

    private CreateExclusionContract() {}

    static boolean supports(ClassNode builder, ClassNode plugin) {
        //? if forge {
        if (builder == null || plugin == null || !OWNER.equals(plugin.name) || !(OWNER + "$CategoryBuilder").equals(builder.name)) {
            return false;
        }
        return producer(builder, "lambda$removeRecipes$15", SUPPLIER)
            && producer(builder, "lambda$addTypedRecipesExcluding$13", SUPPLIER + SUPPLIER)
            && loop(builder, "lambda$removeRecipes$14", "(" + LIST + RECIPE + ")Z", 1)
            && loop(builder, "lambda$addTypedRecipesExcluding$12", "(" + LIST + LIST + RECIPE + ")V", 2)
            && firstInput(plugin);
        //?} else {
        /*return false;
        *///?}
    }

    private static boolean producer(ClassNode builder, String name, String arguments) {
        var code = body(builder, name, "(" + arguments + LIST + ")V");
        return code.stream().filter(node -> call(node, OWNER, "getTypedRecipes",
            "(L" + CRAFTING + "RecipeType;)" + LIST)).count() == 1;
    }

    private static boolean loop(ClassNode builder, String name, String desc, int primary) {
        var code = body(builder, name, desc);
        if (code.size() < 14 || !load(code.get(0), 0)
            || !call(code.get(1), "java/util/List", "iterator", "()Ljava/util/Iterator;")
            || code.stream().filter(node -> node instanceof MethodInsnNode m && m.name.equals("iterator")).count() != 1) {
            return false;
        }
        return load(code.get(10), primary) && load(code.get(11), primary + 2)
            && call(code.get(12), OWNER, "doInputsMatch", MATCH)
            && code.get(13).getOpcode() == Opcodes.IFEQ;
    }

    private static boolean firstInput(ClassNode plugin) {
        var code = body(plugin, "doInputsMatch", MATCH);
        String ingredient = CRAFTING + "Ingredient";
        String stack = "Lnet/minecraft/world/item/ItemStack;";
        return code.size() == 32 && load(code.get(10), 0) && load(code.get(22), 1)
            && code.get(12).getOpcode() == Opcodes.ICONST_0 && code.get(24).getOpcode() == Opcodes.ICONST_0
            && (call(code.get(15), ingredient, "getItems", "()[" + stack)
                || call(code.get(15), ingredient, "m_43908_", "()[" + stack))
            && load(code.get(27), 2) && code.get(28).getOpcode() == Opcodes.ICONST_0
            && code.get(29).getOpcode() == Opcodes.AALOAD
            && call(code.get(30), ingredient, "test", "(" + stack + ")Z")
            && code.get(31).getOpcode() == Opcodes.IRETURN;
    }

    private static List<AbstractInsnNode> body(ClassNode owner, String name, String desc) {
        for (MethodNode method : owner.methods) {
            if (method.name.equals(name) && method.desc.equals(desc) && (method.access & Opcodes.ACC_STATIC) != 0
                && method.tryCatchBlocks.isEmpty()) {
                List<AbstractInsnNode> result = new ArrayList<>();
                for (AbstractInsnNode node : method.instructions) {
                    if (node.getOpcode() >= 0) {
                        result.add(node);
                    }
                }
                return result;
            }
        }
        return List.of();
    }

    private static boolean call(AbstractInsnNode node, String owner, String name, String desc) {
        return node instanceof MethodInsnNode call && owner.equals(call.owner)
            && name.equals(call.name) && desc.equals(call.desc);
    }

    private static boolean load(AbstractInsnNode node, int slot) {
        return node instanceof VarInsnNode arg && arg.getOpcode() == Opcodes.ALOAD && arg.var == slot;
    }
}

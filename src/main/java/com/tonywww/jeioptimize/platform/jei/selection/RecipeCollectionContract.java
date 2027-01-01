package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Reject a changed role reducer, including changes to either lambda behind invokedynamic. */
public final class RecipeCollectionContract {
    private static final String PACKAGE = "mezz/jei/library/gui/recipes/supplier/builder/";
    private static final String BUILDER = PACKAGE + "IngredientSupplierBuilder";
    private static final String SLOT = PACKAGE + "IngredientSlotBuilder";
    private static final String STREAM = "java/util/stream/Stream";
    private static final String VALUES = "()Ljava/util/List;";
    public static final String FLATTEN = "(Ljava/util/Map;Lmezz/jei/api/recipe/RecipeIngredientRole;Ljava/util/List;)V";
    private static final String GRID = "mezz/jei/library/gui/helpers/CraftingGridHelper";
    private static final String LAYOUT = "Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;";
    private static final String INPUT = "Lmezz/jei/api/gui/builder/IRecipeSlotBuilder;";
    private static final String ROLE = "Lmezz/jei/api/recipe/RecipeIngredientRole;";
    private static final String LIST = "Ljava/util/List;";
    public static final String CREATE = "(" + LAYOUT + "II)" + LIST;
    public static final String LEGACY_INPUTS = "(" + LAYOUT + "Lmezz/jei/api/ingredients/IIngredientType;" + LIST + "II)" + LIST;
    public static final String INGREDIENTS = "(" + LAYOUT + LIST + "II)V";

    private RecipeCollectionContract() {}

    static String gridVariant(ClassNode grid, Function<String, ClassNode> resolver) {
        if (grid == null || !GRID.equals(grid.name)) {
            return "";
        }
        ClassNode builder = resolver.apply(BUILDER.replace('/', '.'));
        ClassNode slot = resolver.apply(SLOT.replace('/', '.'));
        if (builder == null || slot == null
            || !calls(builder, "addSlot", "(" + ROLE + "II)" + INPUT, "addSlot")) {
            return "";
        }
        //? if forge {
        if (calls(grid, "createAndSetInputs", LEGACY_INPUTS, "setShapeless", "<init>", "addSlot",
            "setStandardSlotBackground", "add", "setInputs")
            && calls(builder, "addSlot", "(" + ROLE + ")" + INPUT, "get", "<init>", "put")
            && noBackground(slot)) {
            return "Legacy";
        }
        //?}
        if (!supportsRoles(builder, slot) || !rowMajorIndex(grid)
            || !calls(grid, "createAndSetIngredients", INGREDIENTS, "createInputSlots", "setIngredients")) {
            return "";
        }
        //? if >=26.1 {
        /*if (!calls(builder, "addSlot", "(" + ROLE + ")" + INPUT, "<init>", "computeIfAbsent", "add")
            || !calls(grid, "createAndSetIngredientsFromDisplays", INGREDIENTS, "createInputSlots", "setDisplays")
            || !setter(grid, "setDisplays", "add") || !setter(grid, "setIngredients", "add") || !noBackground(slot)) {
            return "";
        }
        *///?} else {
        if (!immutableRoles(builder) || !calls(builder, "addSlot", "(" + ROLE + ")" + INPUT, "requireNonNull", "contains",
            "<init>", "computeIfAbsent", "add") || !setter(grid, "setIngredients", "addIngredients")
            || !calls(slot, "setStandardSlotBackground", "()" + INPUT, "setStandardSlotBackground")
            || !noBackground(resolver.apply((PACKAGE + "IgnoredIngredientSlotBuilder").replace('/', '.')))) {
            return "";
        }
        //?}
        return calls(grid, "createInputSlots", CREATE, "setShapeless", "<init>", "addInputSlot",
            "setStandardSlotBackground", "add")
            || calls(grid, "createInputSlots", CREATE, "setShapeless", "<init>", "addSlot",
            "setStandardSlotBackground", "add") ? "Modern" : "";
    }

    // A caller-supplied Set may implement observable contains(). Only reduce calls on JEI's immutable copy.
    private static boolean immutableRoles(ClassNode builder) {
        boolean copied = false;
        for (var method : builder.methods) {
            AbstractInsnNode previous = null;
            for (var node : method.instructions) {
                if (node.getOpcode() < 0) {
                    continue;
                }
                if (node instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD
                    && field.name.equals("roles") && field.owner.equals(BUILDER)) {
                    if (!call(previous, "java/util/Set", "copyOf", "(Ljava/util/Collection;)Ljava/util/Set;")) {
                        return false;
                    }
                    copied = true;
                }
                previous = node;
            }
        }
        return copied;
    }

    private static boolean noBackground(ClassNode type) {
        if (type == null) {
            return false;
        }
        var body = instructions(type, "setStandardSlotBackground", "()" + INPUT, false);
        return body.size() == 2 && load(body.get(0), 0) && body.get(1).getOpcode() == Opcodes.ARETURN;
    }

    private static boolean setter(ClassNode grid, String name, String add) {
        return calls(grid, name, "(" + LIST + LIST + "II)V", "size", "getShapelessSize", "size", "size",
            "valueOf", "valueOf", "valueOf", "format", "<init>", "size", "getCraftingIndex", "get", "get", add);
    }

    private static boolean rowMajorIndex(ClassNode grid) {
        // The audited 3x3 mapping only inserts gaps. Reject changed control flow or any calls.
        var ops = instructions(grid, "getCraftingIndex", "(III)I", false);
        if (ops.size() != 60) {
            return false;
        }
        StringBuilder mapping = new StringBuilder();
        for (var op : ops) {
            if (op instanceof VarInsnNode v && v.getOpcode() == Opcodes.ILOAD && v.var >= 1 && v.var <= 4) {
                mapping.append("iwhs".charAt(v.var - 1));
            } else if (op instanceof VarInsnNode v && v.getOpcode() == Opcodes.ISTORE && v.var == 4) {
                mapping.append('=');
            } else if (op instanceof org.objectweb.asm.tree.IincInsnNode incr && incr.var == 4 && incr.incr == 1) {
                mapping.append('^');
            } else if (op.getOpcode() >= Opcodes.ICONST_1 && op.getOpcode() <= Opcodes.ICONST_4) {
                mapping.append(op.getOpcode() - Opcodes.ICONST_0);
            } else {
                mapping.append(switch (op.getOpcode()) {
                    case Opcodes.IF_ICMPNE -> '?';
                    case Opcodes.IF_ICMPLE -> '<';
                    case Opcodes.GOTO -> ';';
                    case Opcodes.IADD -> '+';
                    case Opcodes.IMUL -> '*';
                    case Opcodes.IRETURN -> '!';
                    default -> '_';
                });
            }
        }
        return mapping.toString().equals("w1?h3?i3*1+=;h2?i3*1+=;4=;h1?i3+=;w2?i=i1<^i3<^;h2?i3+=;i=s!");
    }

    static boolean calls(ClassNode owner, String name, String desc, String... expected) {
        for (MethodNode method : owner.methods) {
            if (name.equals(method.name) && desc.equals(method.desc) && method.tryCatchBlocks.isEmpty()) {
                int index = 0;
                for (var op : method.instructions) {
                    if (op instanceof MethodInsnNode invoke
                        && (index >= expected.length || !invoke.name.equals(expected[index++]))) {
                        return false;
                    }
                }
                return index == expected.length;
            }
        }
        return false;
    }

    static boolean supportsRoles(ClassNode builder, ClassNode slot) {
        if (builder == null || slot == null || !BUILDER.equals(builder.name) || !SLOT.equals(slot.name)) {
            return false;
        }
        //? if >=26.1 {
        /*String getter = "getAllSlotIngredients";
        *///?} else {
        String getter = "getAllIngredients";
        //?}
        if (slot.methods.stream().noneMatch(m -> getter.equals(m.name) && VALUES.equals(m.desc)
            && (m.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PUBLIC)) == Opcodes.ACC_PUBLIC)) {
            return false;
        }
        List<AbstractInsnNode> code = code(builder, "lambda$buildIngredientSupplier$2", FLATTEN);
        List<AbstractInsnNode> other = code(builder, "lambda$buildIngredientSupplier$0", FLATTEN);
        if (code.isEmpty() == other.isEmpty()) {
            return false;
        }
        if (code.isEmpty()) {
            code = other;
        }
        if (code.size() != 12 || !load(code.get(0), 0) || !load(code.get(1), 1) || !load(code.get(2), 2)
            || !call(code.get(3), "java/util/List", "stream", "()L" + STREAM + ";")
            || !lambda(code.get(4), BUILDER, "lambda$buildIngredientSupplier$1", "(L" + SLOT + ";)L" + STREAM + ";")
            || !call(code.get(5), STREAM, "flatMap", "(Ljava/util/function/Function;)L" + STREAM + ";")
            || !lambda(code.get(6), "java/util/Objects", "nonNull", "(Ljava/lang/Object;)Z")
            || !call(code.get(7), STREAM, "filter", "(Ljava/util/function/Predicate;)L" + STREAM + ";")
            || !call(code.get(8), STREAM, "toList", VALUES)
            || !call(code.get(9), "java/util/Map", "put", "(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;")
            || code.get(10).getOpcode() != Opcodes.POP || code.get(11).getOpcode() != Opcodes.RETURN) {
            return false;
        }
        var mapper = code(builder, "lambda$buildIngredientSupplier$1", "(L" + SLOT + ";)L" + STREAM + ";");
        return mapper.size() == 4 && load(mapper.get(0), 0)
            && call(mapper.get(1), SLOT, getter, VALUES)
            && call(mapper.get(2), "java/util/List", "stream", "()L" + STREAM + ";")
            && mapper.get(3).getOpcode() == Opcodes.ARETURN;
    }

    private static boolean lambda(AbstractInsnNode node, String owner, String name, String desc) {
        return node instanceof InvokeDynamicInsnNode indy
            && indy.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory") && indy.bsm.getName().equals("metafactory")
            && indy.bsmArgs.length == 3 && indy.bsmArgs[1] instanceof Handle target
            && target.getTag() == Opcodes.H_INVOKESTATIC && target.getOwner().equals(owner)
            && target.getName().equals(name) && target.getDesc().equals(desc);
    }

    private static boolean call(AbstractInsnNode node, String owner, String name, String desc) {
        return node instanceof MethodInsnNode m && m.owner.equals(owner) && m.name.equals(name) && m.desc.equals(desc);
    }

    private static boolean load(AbstractInsnNode node, int index) {
        return node instanceof VarInsnNode v && v.getOpcode() == Opcodes.ALOAD && v.var == index;
    }

    private static List<AbstractInsnNode> code(ClassNode owner, String name, String desc) {
        return instructions(owner, name, desc, true);
    }

    private static List<AbstractInsnNode> instructions(ClassNode owner, String name, String desc, boolean isStatic) {
        for (MethodNode method : owner.methods) {
            if (name.equals(method.name) && desc.equals(method.desc) && method.tryCatchBlocks.isEmpty()
                && ((method.access & Opcodes.ACC_STATIC) != 0) == isStatic) {
                List<AbstractInsnNode> instructions = new ArrayList<>();
                for (AbstractInsnNode node : method.instructions) {
                    if (node.getOpcode() >= 0) {
                        instructions.add(node);
                    }
                }
                return instructions;
            }
        }
        return List.of();
    }
}

package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.IincInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;

/** Fail closed when a third-party filter no longer has the necessary condition used by its adapter. */
final class PublicationCallbackContract {
    private static final String STACK = "net/minecraft/world/item/ItemStack";
    private static final String RUNTIME = "(Lmezz/jei/api/runtime/IJeiRuntime;)V";
    private static final String ITEM_TEST = "(L" + STACK + ";)Z";
    private static final String NUCLEAR = "igentuman/nc/compat/jei/JEIPlugin";
    private static final String FLUID = "(Ljava/lang/String;)Z";
    private static final String SENDIMS = "com/tonywww/slashblade_sendims/compat/jei/JEICompat";

    private PublicationCallbackContract() {}

    static boolean partialNbt(ClassNode type) {
        if (type == null || !"net/minecraftforge/common/crafting/PartialNBTIngredient".equals(type.name)
            || !field(type, "items", "Ljava/util/Set;", false)) {
            return false;
        }
        var test = body(type, "test", ITEM_TEST, false);
        return test.size() == 20 && load(test, 0, 1) && branch(test, 1, Opcodes.IFNONNULL, 4)
            && load(test, 4, 0) && fieldRead(test, 5, Opcodes.GETFIELD, type.name, "items")
            && load(test, 6, 1) && call(test, 7, STACK, "getItem", "m_41720_")
            && call(test, 8, "java/util/Set", "contains") && branch(test, 9, Opcodes.IFEQ, 18)
            && test.get(18).getOpcode() == Opcodes.ICONST_0 && test.get(19).getOpcode() == Opcodes.IRETURN;
    }

    static boolean regexHolderSet(ClassNode type) {
        if (type == null || !"dev/latvian/mods/kubejs/holder/RegExHolderSet".equals(type.name)
            || !"net/minecraft/core/HolderSet$ListBacked".equals(type.superName)
            || type.methods.stream().anyMatch(m -> "size".equals(m.name) || "get".equals(m.name))) {
            return false;
        }
        var code = body(type, "contains", "(Lnet/minecraft/core/Holder;)Z", false);
        return code.size() == 13 && load(code, 0, 0) && fieldRead(code, 1, Opcodes.GETFIELD, type.name, "set")
            && branch(code, 2, Opcodes.IFNONNULL, 8) && load(code, 3, 0) && load(code, 4, 0)
            && call(code, 5, type.name, "contents") && call(code, 6, "java/util/Set", "copyOf")
            && fieldRead(code, 7, Opcodes.PUTFIELD, type.name, "set") && load(code, 8, 0)
            && fieldRead(code, 9, Opcodes.GETFIELD, type.name, "set") && load(code, 10, 1)
            && call(code, 11, "java/util/Set", "contains") && code.get(12).getOpcode() == Opcodes.IRETURN;
    }

    private static final String INGREDIENTS = "mezz/jei/library/ingredients/";
    private static final String MANAGER = INGREDIENTS + "IngredientManager";
    private static final String INFO = INGREDIENTS + "IngredientInfo";
    private static final String COLLECTION = "()Ljava/util/Collection;";

    /** The live collection must be exactly a lazy, order-preserving projection of the same rows. */
    static boolean orderedTypedView(ClassNode manager, ClassNode info) {
        if (manager == null || info == null || !MANAGER.equals(manager.name) || !INFO.equals(info.name)
            || !forwardedView(manager, "getAllTypedIngredients") || !forwardedView(manager, "getAllIngredients")) {
            return false;
        }
        var typed = body(info, "getAllTypedIngredients", COLLECTION, false);
        var values = body(info, "getAllIngredients", COLLECTION, false);
        return typed.size() == 4 && indexRead(typed) && typed.get(3).getOpcode() == Opcodes.ARETURN
            && values.size() == 9 && indexRead(values)
            && values.get(3) instanceof InvokeDynamicInsnNode projection
            && projection.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory")
            && projection.bsmArgs.length == 3 && projection.bsmArgs[1] instanceof Handle getter
            && getter.getTag() == Opcodes.H_INVOKEINTERFACE
            && getter.getOwner().equals("mezz/jei/api/ingredients/ITypedIngredient")
            && getter.getName().equals("getIngredient") && getter.getDesc().equals("()Ljava/lang/Object;")
            && call(values, 4, "com/google/common/collect/Collections2", "transform")
            && values.get(5) instanceof VarInsnNode saved && saved.getOpcode() == Opcodes.ASTORE
            && load(values, 6, saved.var) && call(values, 7, "java/util/Collections", "unmodifiableCollection")
            && values.get(8).getOpcode() == Opcodes.ARETURN;
    }

    private static boolean forwardedView(ClassNode manager, String method) {
        var code = body(manager, method, "(Lmezz/jei/api/ingredients/IIngredientType;)Ljava/util/Collection;", false);
        return code.size() == 10 && load(code, 0, 1) && code.get(1).getOpcode() == Opcodes.LDC
            && call(code, 2, "mezz/jei/common/util/ErrorUtil", "checkNotNull")
            && code.get(3).getOpcode() == Opcodes.POP && load(code, 4, 0)
            && fieldRead(code, 5, Opcodes.GETFIELD, MANAGER, "registeredIngredients") && load(code, 6, 1)
            && call(code, 7, INGREDIENTS + "RegisteredIngredients", "getIngredientInfo")
            && call(code, 8, INFO, method) && ((MethodInsnNode) code.get(8)).desc.equals(COLLECTION)
            && code.get(9).getOpcode() == Opcodes.ARETURN;
    }

    private static boolean indexRead(List<AbstractInsnNode> code) {
        return load(code, 0, 0) && fieldRead(code, 1, Opcodes.GETFIELD, INFO, "ingredientIndex")
            && call(code, 2, INGREDIENTS + "RegisteredIngredientIndex", "getAllIngredients")
            && ((MethodInsnNode) code.get(2)).desc.equals(COLLECTION);
    }

    static boolean sendims(ClassNode type) {
        if (type == null || !SENDIMS.equals(type.name)) {
            return false;
        }
        var outer = body(type, "onRuntimeAvailable", RUNTIME, false);
        if (outer.size() != 41 || !load(outer, 5, 1)
            || !call(outer, 6, "mezz/jei/api/runtime/IJeiRuntime", "getIngredientManager")
            || !(outer.get(7) instanceof VarInsnNode store) || store.getOpcode() != Opcodes.ASTORE || store.var != 2
            || !load(outer, 8, 2) || !fieldRead(outer, 9, Opcodes.GETSTATIC, "mezz/jei/api/constants/VanillaTypes", "ITEM_STACK")
            || !call(outer, 10, "mezz/jei/api/runtime/IIngredientManager", "getAllIngredients")
            || !call(outer, 11, "java/util/Collection", "stream")
            || !(outer.get(12) instanceof InvokeDynamicInsnNode factory) || factory.bsmArgs.length != 3
            || !(factory.bsmArgs[1] instanceof Handle lambda) || !SENDIMS.equals(lambda.getOwner())
            || !ITEM_TEST.equals(lambda.getDesc()) || lambda.getTag() != Opcodes.H_INVOKESTATIC
            || !call(outer, 13, "java/util/stream/Stream", "filter")) {
            return false;
        }
        var filter = body(type, lambda.getName(), ITEM_TEST, true);
        return filter.size() == 15 && load(filter, 0, 0)
            && fieldRead(filter, 1, Opcodes.GETSTATIC, "net/minecraft/world/item/Items", "ENCHANTED_BOOK", "f_42690_")
            && call(filter, 2, STACK, "is", "m_150930_") && branch(filter, 3, Opcodes.IFEQ, 13)
            && filter.get(13).getOpcode() == Opcodes.ICONST_0 && filter.get(14).getOpcode() == Opcodes.IRETURN;
    }

    static boolean nuclearCraft(ClassNode type) {
        if (type == null || !NUCLEAR.equals(type.name)
            || !field(type, "ISOTOPE_VARIANT_SUFFIXES", "[Ljava/lang/String;", true)
            || body(type, "hideFuelAndIsotopeVariants", RUNTIME, false).stream().filter(op ->
                op instanceof MethodInsnNode call && op.getOpcode() == Opcodes.INVOKESTATIC && NUCLEAR.equals(call.owner)
                && "isKnownIsotopeFluid".equals(call.name) && FLUID.equals(call.desc)).count() != 1) {
            return false;
        }
        // This adapter replaces the entire helper. Match its loops, operands and concatenation recipe.
        var code = body(type, "isKnownIsotopeFluid", FLUID, true);
        var expected = List.of(Opcodes.INVOKESTATIC, Opcodes.INVOKEINTERFACE, Opcodes.ASTORE, Opcodes.ALOAD,
            Opcodes.INVOKEINTERFACE, Opcodes.IFEQ, Opcodes.ALOAD, Opcodes.INVOKEINTERFACE, Opcodes.CHECKCAST,
            Opcodes.ASTORE, Opcodes.ALOAD, Opcodes.ALOAD, Opcodes.INVOKEVIRTUAL, Opcodes.IFEQ, Opcodes.ICONST_1,
            Opcodes.IRETURN, Opcodes.GETSTATIC, Opcodes.ASTORE, Opcodes.ALOAD, Opcodes.ARRAYLENGTH, Opcodes.ISTORE,
            Opcodes.ICONST_0, Opcodes.ISTORE, Opcodes.ILOAD, Opcodes.ILOAD, Opcodes.IF_ICMPGE, Opcodes.ALOAD,
            Opcodes.ILOAD, Opcodes.AALOAD, Opcodes.ASTORE, Opcodes.ALOAD, Opcodes.ALOAD, Opcodes.ALOAD,
            Opcodes.INVOKEDYNAMIC, Opcodes.INVOKEVIRTUAL, Opcodes.IFEQ, Opcodes.ICONST_1, Opcodes.IRETURN,
            Opcodes.IINC, Opcodes.GOTO, Opcodes.GOTO, Opcodes.ICONST_0, Opcodes.IRETURN);
        return code.stream().map(AbstractInsnNode::getOpcode).toList().equals(expected)
            && code.stream().filter(VarInsnNode.class::isInstance).map(op -> ((VarInsnNode) op).var).toList()
                .equals(List.of(1, 1, 1, 2, 0, 2, 3, 3, 4, 5, 5, 4, 3, 5, 6, 0, 2, 6))
            && call(code, 0, "igentuman/nc/content/materials/Materials", "isotopes")
            && "[Ljava/lang/String;".equals(((FieldInsnNode) code.get(16)).desc)
            && "()Ljava/util/List;".equals(((MethodInsnNode) code.get(0)).desc)
            && call(code, 1, "java/util/List", "iterator") && call(code, 4, "java/util/Iterator", "hasNext")
            && call(code, 7, "java/util/Iterator", "next") && call(code, 12, "java/lang/String", "equals")
            && fieldRead(code, 16, Opcodes.GETSTATIC, NUCLEAR, "ISOTOPE_VARIANT_SUFFIXES")
            && code.get(33) instanceof InvokeDynamicInsnNode concat && concat.bsmArgs.length == 1
            && "java/lang/invoke/StringConcatFactory".equals(concat.bsm.getOwner())
            && "makeConcatWithConstants".equals(concat.bsm.getName()) && "\001\001".equals(concat.bsmArgs[0])
            && call(code, 34, "java/lang/String", "equals")
            && code.get(38) instanceof IincInsnNode increment && increment.var == 5 && increment.incr == 1
            && branch(code, 5, Opcodes.IFEQ, 41) && branch(code, 13, Opcodes.IFEQ, 16)
            && branch(code, 25, Opcodes.IF_ICMPGE, 40) && branch(code, 35, Opcodes.IFEQ, 38)
            && branch(code, 39, Opcodes.GOTO, 23) && branch(code, 40, Opcodes.GOTO, 3);
    }

    private static List<AbstractInsnNode> body(ClassNode type, String name, String desc, boolean isStatic) {
        for (var method : type.methods) {
            if (name.equals(method.name) && desc.equals(method.desc) && method.tryCatchBlocks.isEmpty()
                && ((method.access & Opcodes.ACC_STATIC) != 0) == isStatic) {
                List<AbstractInsnNode> code = new ArrayList<>();
                for (var op : method.instructions) {
                    if (op.getOpcode() >= 0) {
                        code.add(op);
                    }
                }
                return code;
            }
        }
        return List.of();
    }

    private static boolean field(ClassNode type, String name, String desc, boolean isStatic) {
        return type.fields.stream().anyMatch(f -> name.equals(f.name) && desc.equals(f.desc)
            && (f.access & Opcodes.ACC_FINAL) != 0 && ((f.access & Opcodes.ACC_STATIC) != 0) == isStatic);
    }

    private static boolean load(List<AbstractInsnNode> body, int index, int slot) {
        return body.get(index) instanceof VarInsnNode op && op.getOpcode() == Opcodes.ALOAD && op.var == slot;
    }

    private static boolean branch(List<AbstractInsnNode> body, int index, int opcode, int target) {
        if (!(body.get(index) instanceof JumpInsnNode op) || op.getOpcode() != opcode) {
            return false;
        }
        AbstractInsnNode destination = op.label;
        while (destination != null && destination.getOpcode() < 0) {
            destination = destination.getNext();
        }
        return destination == body.get(target);
    }

    private static boolean fieldRead(List<AbstractInsnNode> body, int index, int opcode, String owner, String... names) {
        return body.get(index) instanceof FieldInsnNode field && field.getOpcode() == opcode && field.owner.equals(owner)
            && List.of(names).contains(field.name);
    }

    private static boolean call(List<AbstractInsnNode> body, int index, String owner, String... names) {
        return body.get(index) instanceof MethodInsnNode call && call.owner.equals(owner) && List.of(names).contains(call.name);
    }
}

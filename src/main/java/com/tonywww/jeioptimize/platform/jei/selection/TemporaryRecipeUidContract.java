package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** The local presence index, row factory and immutable record form a single compatibility unit. */
public final class TemporaryRecipeUidContract {
    private static final String COLLECT = "mezz/jei/library/recipes/collect/";
    private static final String INDEX = COLLECT + "IngredientUidIndex";
    private static final String BUCKET = COLLECT + "MatchBuckets";
    private static final String TABLE = "it/unimi/dsi/fastutil/objects/Object2ObjectOpenHashMap";
    private static final String OBJ = "Ljava/lang/Object;";
    private static final String TYPE = "Lmezz/jei/api/ingredients/IIngredientType;";
    private static final String CTOR = "(" + OBJ + OBJ + ")V";
    public static final String WITH = "(" + OBJ + ")L" + BUCKET + ";";
    public static final String ROW = "(" + TYPE + ")Ljava/util/Map;";
    //? if >=26.1 {
    /*public static final String ROLE = "mezz.jei.library.recipes.collect.RecipeIngredientRoleMap";
    private static final String ADD = "(Lmezz/jei/library/ingredients/SlotIngredient;L" + INDEX + ";)V";
    public static final String RECIPE = "(Lmezz/jei/api/recipe/types/IRecipeType;" + OBJ + "Lmezz/jei/library/ingredients/RecipeIngredientSupplier;)V";
    private static final String VARIANT = "Grouped";
    *///?} else {
    public static final String ROLE = "mezz.jei.library.recipes.collect.RecipeMap";
    private static final String ADD = "(Lmezz/jei/api/ingredients/ITypedIngredient;L" + INDEX + ";)V";
    public static final String RECIPE = "(Lmezz/jei/api/recipe/RecipeType;" + OBJ + "Lmezz/jei/api/ingredients/IIngredientSupplier;)V";
    private static final String VARIANT = "Exact";
    //?}

    private TemporaryRecipeUidContract() {}

    public static boolean supports(Function<String, ClassNode> read) {
        var index = read.apply(INDEX.replace('/', '.'));
        if (index == null || !VARIANT.equals(RecipeIndexContract.select(
            read.apply((COLLECT + "IngredientToRecipesMap").replace('/', '.')), index))) return false;
        return immutable(read.apply(BUCKET.replace('/', '.'))) && rowFactory(index) && presence(read.apply(ROLE));
    }

    private static boolean immutable(ClassNode bucket) {
        if (bucket == null || !BUCKET.equals(bucket.name) || !"java/lang/Record".equals(bucket.superName)
            || (bucket.access & Opcodes.ACC_FINAL) == 0 || bucket.fields.size() != 3) return false;
        for (var field : bucket.fields) {
            if ((field.access & Opcodes.ACC_FINAL) == 0) return false;
            if ((field.access & Opcodes.ACC_STATIC) != 0 ? !field.name.equals("EMPTY")
                : !field.desc.equals(OBJ) || !(field.name.equals("exact") || field.name.equals("grouping"))) return false;
        }
        var ctor = body(bucket, "<init>", CTOR, false);
        return ctor.size() == 9 && load(ctor, 0, 0) && call(ctor.get(1), "java/lang/Record", "<init>", "()V")
            && load(ctor, 2, 0) && load(ctor, 3, 1) && field(ctor.get(4), Opcodes.PUTFIELD, "exact")
            && load(ctor, 5, 0) && load(ctor, 6, 2) && field(ctor.get(7), Opcodes.PUTFIELD, "grouping")
            && ctor.get(8).getOpcode() == Opcodes.RETURN && update(bucket, true) && update(bucket, false);
    }

    private static boolean update(ClassNode bucket, boolean exact) {
        var code = body(bucket, exact ? "withExact" : "withGrouping", WITH, false);
        return code.size() == 7 && allocation(code.get(0), BUCKET) && code.get(1).getOpcode() == Opcodes.DUP
            && load(code, exact ? 2 : 4, 1) && load(code, exact ? 3 : 2, 0)
            && field(code.get(exact ? 4 : 3), Opcodes.GETFIELD, exact ? "grouping" : "exact")
            && call(code.get(5), BUCKET, "<init>", CTOR) && code.get(6).getOpcode() == Opcodes.ARETURN;
    }

    private static boolean rowFactory(ClassNode index) {
        var code = body(index, "getOrCreateRow", ROW, false);
        if (code.size() != 7 || !load(code, 0, 0) || !load(code, 2, 1)
            || !(code.get(1) instanceof FieldInsnNode field) || !field.owner.equals(INDEX) || !field.name.equals("rows")
            || !(code.get(3) instanceof InvokeDynamicInsnNode factory) || !lambda(factory, INDEX)
            || !call(code.get(4), "java/util/Map", "computeIfAbsent", "(" + OBJ + "Ljava/util/function/Function;)" + OBJ)
            || !(code.get(5) instanceof TypeInsnNode cast) || !cast.desc.equals("java/util/Map")
            || code.get(6).getOpcode() != Opcodes.ARETURN) return false;
        var handle = (Handle) factory.bsmArgs[1];
        var make = body(index, handle.getName(), ROW, true);
        return handle.getDesc().equals(ROW) && make.size() == 4 && allocation(make.get(0), TABLE)
            && make.get(1).getOpcode() == Opcodes.DUP && call(make.get(2), TABLE, "<init>", "()V")
            && make.get(3).getOpcode() == Opcodes.ARETURN;
    }

    private static boolean presence(ClassNode role) {
        if (role == null || !ROLE.replace('.', '/').equals(role.name)) return false;
        var add = body(role, "addRecipeIngredient", ADD, false);
        int flags = 0;
        for (int i = 0; i < add.size(); ++i) {
            if (!(add.get(i) instanceof MethodInsnNode call) || !call.owner.equals(INDEX)) continue;
            int flag = switch (call.name) {
                case "computeExactIfAbsent" -> 1;
                case "computeGroupingIfAbsent" -> 2;
                default -> 0;
            };
            if (flag == 0 || (flags & flag) != 0 || i < 4 || !load(add, i - 4, 2)
                || !(add.get(i - 1) instanceof InvokeDynamicInsnNode factory) || !lambda(factory, role.name)) return false;
            Handle handle = (Handle) factory.bsmArgs[1];
            var supplier = body(role, handle.getName(), handle.getDesc(), true);
            if (supplier.size() != 2 || !(supplier.get(0) instanceof FieldInsnNode constant)
                || constant.getOpcode() != Opcodes.GETSTATIC || !constant.owner.equals("java/lang/Boolean")
                || !constant.name.equals("TRUE") || supplier.get(1).getOpcode() != Opcodes.ARETURN) return false;
            flags |= flag;
        }
        if (flags != (VARIANT.equals("Exact") ? 1 : 3)) return false;
        int callers = 0;
        for (MethodNode m : role.methods) {
            for (var op : m.instructions) {
                if (call(op, role.name, "addRecipeIngredient", ADD)) {
                    if (!m.name.equals("addRecipe") || !scratch(m)) return false;
                    callers++;
                }
            }
        }
        return callers == 1;
    }

    // A private index is created for one role and consumed once. It never aliases a category table.
    private static boolean scratch(MethodNode method) {
        var code = code(method);
        return RECIPE.equals(method.desc) && method.tryCatchBlocks.isEmpty() && (method.access & Opcodes.ACC_STATIC) == 0
            && code.size() == 29 && allocation(code.get(0), INDEX) && code.get(1).getOpcode() == Opcodes.DUP
            && call(code.get(2), INDEX, "<init>", "()V") && code.get(3) instanceof VarInsnNode store
            && store.getOpcode() == Opcodes.ASTORE && store.var == 4 && load(code, 19, 4) && load(code, 22, 4)
            // At the injection the prefix must leave slots 0..3 intact and only the index in slot 4.
            && load(code, 4, 3) && load(code, 5, 0) && code.get(6) instanceof FieldInsnNode role
            && role.getOpcode() == Opcodes.GETFIELD && role.owner.equals(ROLE.replace('.', '/'))
            && role.name.equals("role") && role.desc.equals("Lmezz/jei/api/recipe/RecipeIngredientRole;")
            && call(code.get(7), VARIANT.equals("Exact") ? "mezz/jei/api/ingredients/IIngredientSupplier"
                : "mezz/jei/library/ingredients/RecipeIngredientSupplier",
                VARIANT.equals("Exact") ? "getIngredients" : "getSlotIngredients", "(" + role.desc + ")Ljava/util/List;")
            && call(code.get(8), "java/util/List", "iterator", "()Ljava/util/Iterator;")
            && code.stream().filter(op -> call(op, "java/util/List", "iterator", "()Ljava/util/Iterator;")).count() == 1
            && call(code.get(20), ROLE.replace('.', '/'), "addRecipeIngredient", ADD)
            && code.stream().filter(op -> op instanceof VarInsnNode v && v.var == 4).count() == 3
            && call(code.get(27), INDEX, "forEach", "(L" + INDEX + "$EntryConsumer;)V")
            && code.get(28).getOpcode() == Opcodes.RETURN;
    }

    private static boolean lambda(InvokeDynamicInsnNode site, String owner) {
        return site.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory") && site.bsmArgs.length == 3
            && site.bsmArgs[1] instanceof Handle handle && handle.getOwner().equals(owner)
            && handle.getTag() == Opcodes.H_INVOKESTATIC;
    }

    private static boolean allocation(AbstractInsnNode op, String owner) {
        return op instanceof TypeInsnNode type && op.getOpcode() == Opcodes.NEW && type.desc.equals(owner);
    }

    private static boolean field(AbstractInsnNode op, int opcode, String name) {
        return op instanceof FieldInsnNode f && f.getOpcode() == opcode && f.owner.equals(BUCKET)
            && f.name.equals(name) && f.desc.equals(OBJ);
    }

    private static boolean load(List<AbstractInsnNode> ops, int i, int variable) {
        return ops.get(i) instanceof VarInsnNode v && v.getOpcode() == Opcodes.ALOAD && v.var == variable;
    }

    private static boolean call(AbstractInsnNode op, String owner, String name, String desc) {
        return op instanceof MethodInsnNode m && m.owner.equals(owner) && m.name.equals(name) && m.desc.equals(desc);
    }

    private static List<AbstractInsnNode> body(ClassNode type, String name, String desc, boolean isStatic) {
        for (var method : type.methods) {
            if (method.name.equals(name) && method.desc.equals(desc) && method.tryCatchBlocks.isEmpty()
                && ((method.access & Opcodes.ACC_STATIC) != 0) == isStatic) return code(method);
        }
        return List.of();
    }

    private static List<AbstractInsnNode> code(MethodNode method) {
        List<AbstractInsnNode> result = new ArrayList<>();
        for (var op : method.instructions) {
            if (op.getOpcode() >= 0) result.add(op);
        }
        return result;
    }
}

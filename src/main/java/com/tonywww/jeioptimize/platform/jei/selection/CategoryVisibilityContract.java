package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;
import java.util.function.Function;

/** Couple the lifetime of projected names to one synchronous Stream.toList, not a returned stream. */
public final class CategoryVisibilityContract {
    private static final String MANAGER = "mezz/jei/library/recipes/RecipeManagerInternal";
    private static final String CONFIG = "mezz/jei/library/config/RecipeCategorySortingConfig";
    private static final String TYPE = "mezz/jei/api/recipe/types/IRecipeType";
    private static final String SORT = "net/mezzdev/config/api/sorting/ISortingConfig";
    private static final String IMPL = "net/mezzdev/config/sorting/SortingConfig";
    private static final String SNAP = "L" + IMPL + "$SortingSnapshot;";
    public static final String COLLECTION = "(Ljava/util/Collection;Lmezz/jei/api/recipe/IFocusGroup;Z)Ljava/util/stream/Stream;";
    public static final String VISIBLE = "(Ljava/util/Collection;L" + TYPE + ";)Z";
    public static final String TO_LIST = "Ljava/util/stream/Stream;toList()Ljava/util/List;";
    public static final String SNAPSHOT = "(Ljava/util/Collection;)" + SNAP;
    public static final String WRITE = "L" + IMPL + ";sortingSnapshot:" + SNAP;

    public static final String HIDDEN = "isCategoryHidden(Lmezz/jei/api/recipe/category/IRecipeCategory;Lmezz/jei/api/recipe/IFocusGroup;)Z";
    public static final String GET_TYPE = "Lmezz/jei/api/recipe/category/IRecipeCategory;getRecipeType()L" + TYPE + ";";

    private CategoryVisibilityContract() {}

    static boolean categoryIdentity(ClassNode manager) {
        if (manager == null) return false;
        int calls = 0;
        for (var method : manager.methods) {
            if (!HIDDEN.equals(method.name + method.desc) || (method.access & Opcodes.ACC_STATIC) != 0) continue;
            for (var op : method.instructions) {
                if (op instanceof MethodInsnNode call && GET_TYPE.equals("L" + call.owner + ";" + call.name + call.desc)) calls++;
            }
        }
        return calls == 1;
    }

    private static boolean guarded(MethodNode cached) {
        var code = new java.util.ArrayList<AbstractInsnNode>();
        for (var op : cached.instructions) if (op.getOpcode() >= 0) code.add(op);
        if (code.size() != 29) return false;
        return load(code.get(0), Opcodes.ALOAD, 1) && call(code.get(1), "java/util/Collection", "isEmpty", "()Z")
            && jump(code.get(2), Opcodes.IFEQ, code.get(23))
            && load(code.get(3), Opcodes.ALOAD, 2) && call(code.get(4), "mezz/jei/api/recipe/IFocusGroup", "isEmpty", "()Z")
            && jump(code.get(5), Opcodes.IFEQ, code.get(23))
            && load(code.get(6), Opcodes.ILOAD, 3) && jump(code.get(7), Opcodes.IFNE, code.get(23))
            && load(code.get(8), Opcodes.ALOAD, 0) && cacheRead(code.get(9))
            && jump(code.get(10), Opcodes.IFNONNULL, code.get(19))
            && load(code.get(11), Opcodes.ALOAD, 0) && load(code.get(12), Opcodes.ALOAD, 0)
            && load(code.get(13), Opcodes.ALOAD, 1) && load(code.get(14), Opcodes.ALOAD, 2)
            && code.get(15).getOpcode() == Opcodes.ICONST_0
            && call(code.get(16), MANAGER, "getRecipeCategoriesUncached", COLLECTION)
            && call(code.get(17), "java/util/stream/Stream", "toList", "()Ljava/util/List;")
            && cacheRead(code.get(20)) && call(code.get(21), "java/util/List", "stream", "()Ljava/util/stream/Stream;")
            && code.get(22).getOpcode() == Opcodes.ARETURN && load(code.get(23), Opcodes.ALOAD, 0)
            && load(code.get(24), Opcodes.ALOAD, 1) && load(code.get(25), Opcodes.ALOAD, 2)
            && load(code.get(26), Opcodes.ILOAD, 3)
            && call(code.get(27), MANAGER, "getRecipeCategoriesUncached", COLLECTION)
            && code.get(28).getOpcode() == Opcodes.ARETURN;
    }

    private static boolean load(AbstractInsnNode op, int opcode, int slot) {
        return op instanceof VarInsnNode v && v.getOpcode() == opcode && v.var == slot;
    }

    private static boolean jump(AbstractInsnNode op, int opcode, AbstractInsnNode target) {
        return op instanceof JumpInsnNode j && j.getOpcode() == opcode && real(j.label, true) == target;
    }

    private static boolean cacheRead(AbstractInsnNode op) {
        return op instanceof FieldInsnNode f && f.getOpcode() == Opcodes.GETFIELD && f.owner.equals(MANAGER)
            && f.name.equals("recipeCategoriesVisibleCache") && f.desc.equals("Ljava/util/List;");
    }

    static boolean supports(Function<String, ClassNode> resolve) {
        ClassNode manager = resolve.apply(MANAGER.replace('/', '.'));
        ClassNode config = resolve.apply(CONFIG.replace('/', '.'));
        if (!immutable(manager, "recipeTypes", "Ljava/util/List;")
            || !immutable(manager, "recipeCategorySortingConfig", "L" + CONFIG + ";")
            || !immutable(config, "sortingConfig", "L" + SORT + ";")) return false;
        var cached = method(manager, "getRecipeCategoriesCached", COLLECTION);
        var visible = method(config, "isRecipeCategoryVisible", VISIBLE);
        if (cached == null || visible == null || !guarded(cached)) return false;
        int terminals = 0;
        for (var op : cached.instructions) {
            if (call(op, "java/util/stream/Stream", "toList", "()Ljava/util/List;")) {
                if (!call(real(op, false), MANAGER, "getRecipeCategoriesUncached", COLLECTION)
                    || !(real(op, true) instanceof FieldInsnNode store && store.getOpcode() == Opcodes.PUTFIELD
                        && store.owner.equals(MANAGER) && store.name.equals("recipeCategoriesVisibleCache"))) return false;
                terminals++;
            }
        }

        int projections = 0, checks = 0;
        for (var op : visible.instructions) {
            if (call(op, "java/util/stream/Stream", "toList", "()Ljava/util/List;")) {
                var map = real(op, false);
                if (!call(map, "java/util/stream/Stream", "map", "(Ljava/util/function/Function;)Ljava/util/stream/Stream;")
                    || !(real(map, false) instanceof InvokeDynamicInsnNode factory)
                    || factory.bsmArgs.length < 2 || !(factory.bsmArgs[1] instanceof org.objectweb.asm.Handle fn)
                    || !fn.getOwner().equals(CONFIG) || !fn.getName().equals("getRecipeCategoryString")
                    || !call(real(factory, false), "java/util/Collection", "stream", "()Ljava/util/stream/Stream;")) return false;
                projections++;
            }
            if (call(op, SORT, "isVisible", "(Ljava/util/Collection;Ljava/lang/Object;)Z")) checks++;
        }
        if (terminals != 1 || projections != 1 || checks != 1) return false;
        var projection = config.methods.stream().filter(m -> m.name.equals("getRecipeCategoryString")
            && m.desc.equals("(L" + TYPE + ";)Ljava/lang/String;") && (m.access & Opcodes.ACC_STATIC) != 0)
            .findFirst().orElse(null);
        if (projection == null) return false;
        int step = 0;
        for (var op : projection.instructions) {
            if (op.getOpcode() < 0) continue;
            if (step == 0 && op.getOpcode() == Opcodes.ALOAD
                || step == 1 && call(op, TYPE, "getUid", "()Lnet/minecraft/resources/Identifier;")
                || step == 2 && call(op, "net/minecraft/resources/Identifier", "toString", "()Ljava/lang/String;")
                || step == 3 && op.getOpcode() == Opcodes.ARETURN) step++;
            else return false;
        }
        if (step != 4) return false;

        for (String impl : List.of(TYPE + "$JeiRecipeType",
            "mezz/jei/api/recipe/types/IRecipeHolderType$JeiRecipeHolderType")) {
            ClassNode node = resolve.apply(impl.replace('/', '.'));
            String id = "Lnet/minecraft/resources/Identifier;";
            MethodNode getter = method(node, "getUid", "()" + id);
            if (!immutable(node, "uid", id) || getter == null) return false;
            int steps = 0;
            for (var op : getter.instructions) {
                if (op.getOpcode() < 0) continue;
                if (op.getOpcode() == Opcodes.ALOAD && steps == 0
                    || op instanceof FieldInsnNode f && steps == 1 && f.getOpcode() == Opcodes.GETFIELD
                    && f.owner.equals(impl) && f.name.equals("uid")
                    || op.getOpcode() == Opcodes.ARETURN && steps == 2) steps++;
                else return false;
            }
            if (steps != 3) return false;
        }
        return method(resolve.apply(IMPL.replace('/', '.')), "isVisible",
            "(Ljava/util/Collection;Ljava/lang/Object;)Z") != null;
    }

    static boolean profile(ClassNode config) {
        var m = method(config, "getSortingSnapshot", SNAPSHOT);
        if (m == null) return false;
        int writes = 0;
        for (var op : m.instructions) {
            if (op instanceof FieldInsnNode f && f.getOpcode() == Opcodes.PUTFIELD && f.owner.equals(IMPL)
                && f.name.equals("sortingSnapshot") && f.desc.equals(SNAP)) writes++;
        }
        return writes == 1;
    }

    private static boolean immutable(ClassNode c, String name, String desc) {
        return c != null && c.fields.stream().anyMatch(f -> f.name.equals(name) && f.desc.equals(desc)
            && (f.access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) == Opcodes.ACC_FINAL);
    }

    private static MethodNode method(ClassNode c, String name, String desc) {
        return c == null ? null : c.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals(desc)
            && (m.access & Opcodes.ACC_STATIC) == 0).findFirst().orElse(null);
    }

    private static boolean call(AbstractInsnNode op, String owner, String name, String desc) {
        return op instanceof MethodInsnNode m && owner.equals(m.owner) && name.equals(m.name) && desc.equals(m.desc);
    }

    private static AbstractInsnNode real(AbstractInsnNode op, boolean forward) {
        do {
            op = forward ? op.getNext() : op.getPrevious();
        } while (op != null && op.getOpcode() < 0);
        return op;
    }
}

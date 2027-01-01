package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.ArrayList;
import java.util.List;

/** Select the complete reader/writer pair before any map is constructed. */
public final class RecipeIndexContract {
    private static final String PACKAGE = "mezz/jei/library/recipes/collect/";
    private static final String RECIPES = PACKAGE + "IngredientToRecipesMap";
    private static final String INDEX = PACKAGE + "IngredientUidIndex";
    private static final String BUCKET = PACKAGE + "MatchBuckets";
    private static final String OPEN_MAP = "it/unimi/dsi/fastutil/objects/Object2ObjectOpenHashMap";
    private static final String TYPE = "Lmezz/jei/api/ingredients/IIngredientType;";
    private static final String OBJECT = "Ljava/lang/Object;";
    private static final String LIST = ")Ljava/util/List;";
    // A bare "get" can be pinned to the compile-time JEI overload when Loom remaps the jar.
    // Keep the selected runtime ABI and its injection descriptor identical.
    public static final String LEGACY_GET = "(" + OBJECT + LIST;
    public static final String EXACT_GET = "(" + TYPE + OBJECT + LIST;
    public static final String GROUPED_GET = "(" + TYPE + OBJECT + OBJECT + LIST;
    private static final String WRITE = "(" + OBJECT + TYPE + OBJECT + ")V";
    private static final String MAP = "java/util/Map.";
    private static final String ARRAY = "java/util/ArrayList.";
    private static final String UNMODIFIABLE = "java/util/Collections.unmodifiableList";
    private static final String EMPTY = "java/util/Collections.emptyList";

    private RecipeIndexContract() {}

    static String select(ClassNode target, ClassNode index) {
        if (target == null || !RECIPES.equals(target.name) || target.fields.size() != 1
            || !"java/lang/Object".equals(target.superName) || !target.interfaces.isEmpty()) {
            return "";
        }
        var field = target.fields.get(0);
        if (field.name.equals("uidToRecipes") && field.desc.equals("Ljava/util/Map;")
            && target.methods.size() == 5 && creates(target, OPEN_MAP)
            && calls(target, "add", "(" + OBJECT + "Ljava/util/Collection;)V", "java/util/Collection.iterator",
                "java/util/Iterator.hasNext", "java/util/Iterator.next", MAP + "computeIfAbsent", "java/util/List.add")
            && calls(target, "get", LEGACY_GET, MAP + "get", EMPTY, UNMODIFIABLE)
            && calls(target, "compact", "()V", MAP + "values", "java/util/Collection.forEach")) {
            return "Legacy";
        }
        if (!field.name.equals("recipes") || !field.desc.equals("L" + INDEX + ";")
            || index == null || !INDEX.equals(index.name) || !creates(index, "java/util/HashMap")
            || !creates(index, OPEN_MAP) || !typedWrite(index, "Exact", "exact")
            || !calls(target, "addExact", WRITE, INDEX + ".computeExactIfAbsent", ARRAY + "add")
            || !calls(target, "compact", "()V", INDEX + ".forEach")) {
            return "";
        }
        if (target.methods.size() == 5
            && calls(index, "get", "(" + TYPE + OBJECT + ")L" + BUCKET + ";",
                MAP + "get", BUCKET + ".empty", BUCKET + ".empty", MAP + "getOrDefault")
            && calls(target, "get", EXACT_GET, INDEX + ".get", BUCKET + ".exact", EMPTY, UNMODIFIABLE)) {
            return "Exact";
        }
        if (target.methods.size() == 7 && typedWrite(index, "Grouping", "grouping")
            && calls(index, "get", "(" + TYPE + OBJECT + OBJECT + ")L" + BUCKET + ";",
                MAP + "get", BUCKET + ".empty", BUCKET + ".empty", MAP + "getOrDefault", "java/util/Objects.equals",
                BUCKET + ".empty", MAP + "getOrDefault", BUCKET + ".exact", BUCKET + ".grouping", BUCKET + ".<init>")
            && calls(target, "addGrouping", WRITE, INDEX + ".computeGroupingIfAbsent", ARRAY + "add")
            && calls(target, "get", GROUPED_GET, INDEX + ".get", BUCKET + ".exact",
                BUCKET + ".grouping", RECIPES + ".unmodifiable", BUCKET + ".grouping", BUCKET + ".exact",
                UNMODIFIABLE, BUCKET + ".exact", ARRAY + "stream", BUCKET + ".grouping", ARRAY + "stream",
                "java/util/stream/Stream.concat", "java/util/stream/Stream.distinct", "java/util/stream/Stream.toList")
            && calls(target, "unmodifiable", "(Ljava/util/ArrayList;" + LIST, EMPTY, UNMODIFIABLE)) {
            return "Grouped";
        }
        return "";
    }

    private static boolean typedWrite(ClassNode index, String kind, String accessor) {
        return calls(index, "compute" + kind + "IfAbsent", "(" + TYPE + OBJECT + "Ljava/util/function/Supplier;)" + OBJECT,
            INDEX + ".getOrCreateRow", BUCKET + ".empty", MAP + "getOrDefault", BUCKET + "." + accessor,
            "java/util/function/Supplier.get", BUCKET + ".with" + kind, MAP + "put");
    }

    private static boolean creates(ClassNode owner, String type) {
        for (MethodNode method : owner.methods) {
            for (var instruction : method.instructions) {
                if (instruction instanceof TypeInsnNode allocation && allocation.getOpcode() == Opcodes.NEW
                    && allocation.desc.equals(type)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean calls(ClassNode owner, String name, String descriptor, String... expected) {
        for (MethodNode method : owner.methods) {
            if (!method.name.equals(name) || !method.desc.equals(descriptor) || !method.tryCatchBlocks.isEmpty()) {
                continue;
            }
            List<String> actual = new ArrayList<>();
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call) {
                    actual.add(call.owner + "." + call.name);
                } else if (instruction instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETSTATIC
                    && field.owner.equals("java/util/Collections") && field.name.equals("EMPTY_LIST")) {
                    actual.add(EMPTY); // JEI's optimized distribution inlines Collections.emptyList().
                }
            }
            return actual.equals(List.of(expected));
        }
        return false;
    }
}

package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.function.Function;

/** Legacy JEI registration and read endpoints. Never guess local slots on a newer reader. */
public final class RecipeTraceContract {
    private static final String MANAGER = "mezz/jei/library/recipes/RecipeManagerInternal";
    private static final String MAP = "mezz/jei/library/recipes/collect/RecipeMap";
    private static final String TABLE = "mezz/jei/library/recipes/collect/RecipeIngredientTable";
    private static final String TYPE = "Lmezz/jei/api/recipe/RecipeType;";
    private static final String TYPED = "mezz/jei/api/ingredients/ITypedIngredient";
    private static final String ITEM = "Ljava/lang/Object;";
    public static final String ADD = "(" + TYPE + "Ljava/util/List;)V";
    private static final String PARAMS = "(Lmezz/jei/api/recipe/category/IRecipeCategory;" + ITEM + "Ljava/util/Set;";
    private static final String SUPPLIED = ")Lmezz/jei/library/ingredients/RecipeIngredientSupplier;";
    public static final String LEGACY = PARAMS + ")Z";
    public static final String EXACT = PARAMS + SUPPLIED;
    public static final String MODERN = PARAMS + "Lnet/minecraft/util/context/ContextMap;" + SUPPLIED;
    private static final String ONE = "L" + MANAGER + ";addRecipe" + LEGACY;
    private static final String TYPED_KEY = "Lmezz/jei/api/ingredients/IIngredientType;" + ITEM;
    public static final String READ_EXACT = "(" + TYPE + TYPED_KEY + ")Ljava/util/List;";
    public static final String READ_GROUPED = "(Lmezz/jei/api/recipe/types/IRecipeType;" + TYPED_KEY + ITEM + ")Ljava/util/List;";
    public static final String EXACT_WRITE = "(" + ITEM + TYPE + TYPED_KEY + ")V";
    public static final String MODERN_WRITE = "(" + ITEM + "Lmezz/jei/api/recipe/types/IRecipeType;" + TYPED_KEY + ")V";
    public static final String UID = "(L" + TYPED + ";)" + ITEM;
    public static final String WRITE = "(" + ITEM + TYPE + "Ljava/util/Collection;)V";
    public static final String GET = "(" + TYPE + ITEM + ")Ljava/util/List;";
    //? if >=26.1 {
    /*private static final String ADD_STATION = "addCraftingStationForCategory";
    *///?} else {
    private static final String ADD_STATION = "addCatalystForCategory";
    //?}
    private static final String STATION_ARGS = "(" + TYPE + "L" + TYPED + ";)V";
    public static final String STATION = ADD_STATION + STATION_ARGS;

    static boolean station(ClassNode owner) {
        return find(owner, ADD_STATION, STATION_ARGS) != null;
    }

    private RecipeTraceContract() {}

    public static final String MODERN_HELPER = "getIngredientSupplier(Ljava/lang/Object;L" + "mezz/jei/api/"
        + "recipe/category/IRecipeCategory;Lmezz/jei/library/ingredients/IIngredientManagerInternal;"
        + "Lnet/minecraft/util/context/ContextMap;)Lmezz/jei/library/ingredients/RecipeIngredientSupplier;";
    private static final String HELPER = "getIngredientSupplier(Ljava/lang/Object;Lmezz/jei/api/recipe/category/IRecipeCategory;"
        + "Lmezz/jei/api/runtime/IIngredientManager;";
    public static final String OLD_HELPER = HELPER + ")Lmezz/jei/library/ingredients/IIngredientSupplier;";
    public static final String API_HELPER = HELPER + ")Lmezz/jei/api/ingredients/IIngredientSupplier;";
    public static final String TYPED_HELPER = HELPER + "Ljava/util/Set;" + SUPPLIED;
    public static final String OLD_BUILD = "buildIngredientSupplier()Lmezz/jei/library/ingredients/IIngredientSupplier;";
    public static final String API_BUILD = "buildIngredientSupplier()Lmezz/jei/api/ingredients/IIngredientSupplier;";
    public static final String TYPED_BUILD = "buildIngredientSupplier(" + SUPPLIED;

    public static final String REGISTER = "registerCategories(Lmezz/jei/api/registration/IRecipeCategoryRegistration;)V";
    public static final String FUEL = "Lmezz/jei/library/plugins/vanilla/cooking/fuel/FuelRecipeMaker;"
        + "getFuelRecipes(Lmezz/jei/api/runtime/IIngredientManager;)Ljava/util/List;";
    public static final String COLLECT = "Ljava/util/stream/Stream;toList()Ljava/util/List;";
    public static final String CATEGORIES = "Lmezz/jei/api/registration/IRecipeCategoryRegistration;"
        + "addRecipeCategories([Lmezz/jei/api/recipe/category/IRecipeCategory;)V";

    public static final String FILTER = "(Lmezz/jei/api/ingredients/IIngredientType;)Ljava/util/List;";
    public static final String ELEMENT = "(Lmezz/jei/api/ingredients/IIngredientType;L" + TYPED + ";)Ljava/util/Optional;";

    static boolean visibleOrder(ClassNode node) {
        var caller = find(node, "getFilteredIngredients", FILTER);
        if (caller == null) return false;
        int observed = 0, matches = 0;
        for (var method : node.methods) {
            if (method.desc.equals(ELEMENT) && method.name.matches("lambda[$]getFilteredIngredients[$][01245]")
                && (method.access & Opcodes.ACC_STATIC) != 0) matches++;
        }
        for (var op : caller.instructions) {
            if (op instanceof MethodInsnNode invoke && (invoke.name.equals("parallel")
                || invoke.name.equals("parallelStream") || invoke.name.equals("unordered"))) return false;
            if (op instanceof org.objectweb.asm.tree.InvokeDynamicInsnNode lambda && lambda.bsmArgs.length >= 2
                && lambda.bsmArgs[1] instanceof org.objectweb.asm.Handle handle && handle.getOwner().equals(node.name)
                && handle.getName().matches("lambda[$]getFilteredIngredients[$][01245]") && handle.getDesc().equals(ELEMENT)) observed++;
        }
        return observed == 1 && matches == 1;
    }

    static boolean vanilla(ClassNode plugin) {
        if (plugin == null) return false;
        for (var method : plugin.methods) {
            if (!REGISTER.equals(method.name + method.desc) || (method.access & Opcodes.ACC_STATIC) != 0) continue;
            int step = 0, constructors = 0, returns = 0;
            for (var op : method.instructions) {
                if (op.getOpcode() == Opcodes.RETURN) {
                    if (step != 3) return false;
                    returns++;
                }
                if (!(op instanceof MethodInsnNode invoke)) continue;
                String key = "L" + invoke.owner + ";" + invoke.name + invoke.desc;
                if (FUEL.equals(key) || COLLECT.equals(key) || CATEGORIES.equals(key)) {
                    if (step == 0 && FUEL.equals(key) || step == 1 && COLLECT.equals(key)
                        || step == 2 && CATEGORIES.equals(key)) step++;
                    else return false;
                } else if (step == 2 && invoke.name.equals("<init>") && invoke.owner.endsWith("Category")) {
                    constructors++;
                }
            }
            return step == 3 && constructors > 0 && returns == 1;
        }
        return false;
    }

    static boolean provider(ClassNode node) {
        if (node == null) return false;
        String expected = switch (node.name) {
            case "com/minecolonies/core/compatibility/jei/JobBasedRecipeCategory" -> "addToolSlot(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;Lcom/minecolonies/api/equipment/registry/EquipmentTypeEntry;IIZ)V";
            case "com/minecolonies/api/equipment/registry/EquipmentTypeEntry" -> "checkIsEquipment(Lnet/minecraft/world/item/ItemStack;)Z";
            case "com/lowdragmc/lowdraglib/jei/ModularUIRecipeCategory" -> "getModularWrapper(Ljava/lang/Object;)Lcom/lowdragmc/lowdraglib/jei/ModularWrapper;";
            case "com/simibubi/create/compat/jei/category/CreateRecipeCategory" -> "registerRecipes(Lmezz/jei/api/registration/IRecipeRegistration;)V";
            case "net/silentchaos512/gear/crafting/ingredient/BlueprintIngredient" -> "items()Ljava/util/stream/Stream;";
            default -> "";
        };
        for (var method : node.methods) {
            if (!expected.equals(method.name + method.desc) || (method.access & Opcodes.ACC_STATIC) != 0) continue;
            boolean create = method.name.equals("registerRecipes");
            if (!create && !method.name.equals("items")) return true;
            int calls = 0;
            for (var op : method.instructions) {
                if (op instanceof MethodInsnNode call && (create
                    ? call.owner.equals("java/util/function/Supplier") && call.name.equals("get")
                        && call.desc.equals("()Ljava/lang/Object;")
                    : call.owner.equals("java/util/stream/Stream") && call.name.equals("filter")
                        && call.desc.equals("(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;"))) calls++;
            }
            return calls == 1;
        }
        return false;
    }

    static boolean cost(String name, ClassNode node, boolean trace, boolean detail) {
        if (node == null) return false;
        boolean slots = node.fields.stream().anyMatch(f -> f.name.equals("ingredientSlotBuilders")
            && f.desc.equals("Ljava/util/Map;") && (f.access & Opcodes.ACC_FINAL) != 0);
        boolean focus = node.fields.stream().anyMatch(f -> f.name.equals("focusLinkedSlots")
            && f.desc.equals("Ljava/util/List;") && (f.access & Opcodes.ACC_FINAL) != 0);
        boolean builder = node.methods.stream().anyMatch(m -> m.name.equals("buildIngredientSupplier")
            && m.desc.startsWith("()Lmezz/jei/library/ingredients/") && (m.access & Opcodes.ACC_STATIC) == 0);
        if (name.endsWith("$LegacySlots")) return builder && slots && !focus;
        if (name.endsWith("$Slots")) return builder && slots && focus;
        if (name.endsWith("$Build")) return builder;
        if (name.endsWith("$Layout")) {
            int sites = 0;
            for (var m : node.methods) {
                if (!java.util.List.of(OLD_HELPER, API_HELPER, TYPED_HELPER, MODERN_HELPER)
                    .contains(m.name + m.desc) || (m.access & Opcodes.ACC_STATIC) == 0) continue;
                for (var op : m.instructions) {
                    if (op instanceof MethodInsnNode call && call.name.equals("setRecipe")
                        && call.owner.equals("mezz/jei/api/recipe/category/IRecipeCategory")
                        && call.desc.equals("(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;Ljava/lang/Object;Lmezz/jei/api/recipe/IFocusGroup;)V")) sites++;
                }
            }
            return sites == 1;
        }
        if (name.endsWith("$Uids")) return detail && find(node, "getIngredientUid", UID) != null;
        if (name.endsWith("$Writes")) return detail && (find(node, "add", WRITE) != null
            || reader(node, false) || reader(node, true));
        if (name.endsWith("$Typed")) {
            if (node.fields.stream().noneMatch(f -> f.name.equals("role")
                && f.desc.equals("Lmezz/jei/api/recipe/RecipeIngredientRole;") && (f.access & Opcodes.ACC_FINAL) != 0)) return false;
            int sites = 0;
            for (var m : node.methods) {
                if (!m.name.equals("addRecipeIngredient")) continue;
                for (var op : m.instructions) {
                    if (op instanceof MethodInsnNode call && call.name.equals("computeExactIfAbsent")
                        && call.owner.equals("mezz/jei/library/recipes/collect/IngredientUidIndex")
                        && call.desc.equals("(" + TYPED_KEY + "Ljava/util/function/Supplier;)Ljava/lang/Object;")) sites++;
                }
            }
            return sites == 1;
        }
        //? if >=26.1 {
        /*return trace && name.endsWith("$Grouped") && reader(node, true);
        *///?} else {
        return trace && name.endsWith("$Exact") && reader(node, false);
        //?}
    }

    static boolean entry(ClassNode node) {
        int variants = 0;
        for (String descriptor : java.util.List.of(LEGACY, EXACT, MODERN)) {
            if (find(node, "addRecipe", descriptor) != null) variants++;
        }
        return variants == 1;
    }

    static boolean reader(ClassNode node, boolean grouped) {
        if (grouped) {
            return find(node, "get", READ_GROUPED) != null && find(node, "addExact", MODERN_WRITE) != null
                && find(node, "addGrouping", MODERN_WRITE) != null;
        }
        return find(node, "get", READ_EXACT) != null && find(node, "addExact", EXACT_WRITE) != null;
    }

    static boolean legacy(Function<String, ClassNode> resolve) {
        ClassNode manager = resolve.apply(MANAGER.replace('/', '.'));
        ClassNode map = resolve.apply(MAP.replace('/', '.'));
        ClassNode table = resolve.apply(TABLE.replace('/', '.'));
        MethodNode add = find(manager, "addRecipes", ADD);
        MethodNode uid = find(map, "getIngredientUid", UID);
        if (add == null || uid == null || find(table, "get", GET) == null || find(table, "add", WRITE) == null
            || map.fields.stream().noneMatch(f -> f.name.equals("role")
                && f.desc.equals("Lmezz/jei/api/recipe/RecipeIngredientRole;") && (f.access & Opcodes.ACC_FINAL) != 0)) return false;
        int sites = 0;
        for (var op : add.instructions) {
            if (op instanceof MethodInsnNode m && ONE.equals("L" + m.owner + ";" + m.name + m.desc)) sites++;
        }
        int returns = 0, locals = 0;
        for (var op : uid.instructions) {
            if (op instanceof VarInsnNode v && v.getOpcode() == Opcodes.ASTORE && (v.var == 2 || v.var == 3)) {
                var prev = op.getPrevious();
                while (prev != null && prev.getOpcode() < 0) prev = prev.getPrevious();
                if (!(prev instanceof MethodInsnNode m) || !m.owner.equals(TYPED) || v.var != locals + 2
                    || !(m.name + m.desc).equals(v.var == 2 ? "getType()Lmezz/jei/api/ingredients/IIngredientType;"
                        : "getIngredient()" + ITEM)) return false;
                locals++;
            }
            if (op.getOpcode() == Opcodes.ARETURN) {
                if (locals != 2) return false;
                returns++;
            }
        }
        return sites == 1 && returns == 2;
    }

    private static MethodNode find(ClassNode node, String name, String desc) {
        return node == null ? null : node.methods.stream().filter(m -> m.name.equals(name)
            && m.desc.equals(desc) && (m.access & Opcodes.ACC_STATIC) == 0).findFirst().orElse(null);
    }
}

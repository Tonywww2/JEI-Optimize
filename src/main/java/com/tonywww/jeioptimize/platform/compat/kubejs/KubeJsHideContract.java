package com.tonywww.jeioptimize.platform.compat.kubejs;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;

/** Only the event whose hide loop independently tests each entry and adds matches to a set. */
public final class KubeJsHideContract {
    private static final String EVENT = "dev/latvian/mods/kubejs/integration/forge/jei/HideJEIEventJS";
    private static final String REMOVE_EVENT = "dev/latvian/mods/kubejs/integration/jei/JEIRemoveEntriesKubeEvent";
    private static final String ENTRY_TYPE = "dev/latvian/mods/kubejs/recipe/viewer/RecipeViewerEntryType";
    private static final String REMOVE_ARGS = "(Ldev/latvian/mods/rhino/Context;Ljava/lang/Object;)";

    private KubeJsHideContract() {}

    /** The measured phase covers each category lookup, the ID checks and any hide notification. */
    public static boolean matchesRemoveRecipes(ClassNode target) {
        String recipe = "mezz/jei/api/recipe/";
        if (target == null || !"dev/latvian/mods/kubejs/integration/jei/JEIRemoveRecipesKubeEvent".equals(target.name)
            || !field(target, "recipeManager", "L" + recipe + "IRecipeManager;")
            || !field(target, "categories", "Ljava/util/Map;")) {
            return false;
        }
        MethodNode after = method(target, "afterPosted", "(Ldev/latvian/mods/kubejs/event/EventResult;)V");
        if (after == null || (after.access & Opcodes.ACC_PUBLIC) == 0 || !after.tryCatchBlocks.isEmpty()) return false;
        List<String> calls = new ArrayList<>();
        int returns = 0;
        for (var op : after.instructions) {
            if (op.getOpcode() == Opcodes.RETURN) returns++;
            if (op instanceof MethodInsnNode call && call.owner.startsWith(recipe)) {
                if (op.getOpcode() != Opcodes.INVOKEINTERFACE) return false;
                calls.add(call.owner.substring(recipe.length()) + "." + call.name + call.desc);
            }
        }
        String type = "L" + recipe + "types/IRecipeType;";
        return returns == 1 && calls.equals(List.of(
            "category/IRecipeCategory.getRecipeType()" + type,
            "IRecipeManager.createRecipeLookup(" + type + ")L" + recipe + "IRecipeLookup;",
            "IRecipeLookup.get()Ljava/util/stream/Stream;",
            "category/IRecipeCategory.getIdentifier(Ljava/lang/Object;)Lnet/minecraft/resources/Identifier;",
            "category/IRecipeCategory.getRecipeType()" + type,
            "IRecipeManager.hideRecipes(" + type + "Ljava/util/Collection;)V"));
    }

    /** Only the exact lazy registry projection that tests each holder's namespace:path with find(). */
    public static boolean matchesRegexLookup(ClassNode target) {
        String owner = "dev/latvian/mods/kubejs/holder/RegExHolderSet";
        String getter = "()Ljava/util/List;";
        String lookup = "net/minecraft/core/HolderLookup$RegistryLookup";
        String reference = "net/minecraft/core/Holder$Reference";
        String signature = "(L" + reference + ";)Z";
        if (target == null || !owner.equals(target.name)
            || !field(target, "pattern", "Ljava/util/regex/Pattern;")
            || !field(target, "registryLookup", "L" + lookup + ";")
            || !operations(target, "contents", getter).equals(List.of(
                "load 0", "listLjava/util/List;", Opcodes.IFNONNULL, 13,
                "load 0", "load 0", "registryLookupL" + lookup + ";",
                lookup + ".listElements()Ljava/util/stream/Stream;", "load 0", Opcodes.INVOKEDYNAMIC,
                "java/util/stream/Stream.filter(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;",
                "java/util/stream/Stream.toList()Ljava/util/List;",
                "java/util/List.copyOf(Ljava/util/Collection;)Ljava/util/List;", "set listLjava/util/List;",
                "load 0", "listLjava/util/List;", Opcodes.ARETURN))) {
            return false;
        }
        for (var insn : method(target, "contents", getter).instructions) {
            if (insn instanceof InvokeDynamicInsnNode dyn) {
                return "java/lang/invoke/LambdaMetafactory".equals(dyn.bsm.getOwner())
                    && "metafactory".equals(dyn.bsm.getName()) && "test".equals(dyn.name)
                    && ("(L" + owner + ";)Ljava/util/function/Predicate;").equals(dyn.desc)
                    && dyn.bsmArgs.length == 3
                    && Type.getMethodType("(Ljava/lang/Object;)Z").equals(dyn.bsmArgs[0])
                    && Type.getMethodType(signature).equals(dyn.bsmArgs[2])
                    && dyn.bsmArgs[1] instanceof Handle handle && handle.getTag() == Opcodes.H_INVOKEVIRTUAL
                    && owner.equals(handle.getOwner()) && signature.equals(handle.getDesc())
                    && operations(target, handle.getName(), signature).equals(List.of(
                        "load 0", "patternLjava/util/regex/Pattern;", "load 1",
                        reference + ".key()Lnet/minecraft/resources/ResourceKey;",
                        "net/minecraft/resources/ResourceKey.identifier()Lnet/minecraft/resources/Identifier;",
                        "net/minecraft/resources/Identifier.toString()Ljava/lang/String;",
                        "java/util/regex/Pattern.matcher(Ljava/lang/CharSequence;)Ljava/util/regex/Matcher;",
                        "java/util/regex/Matcher.find()Z", Opcodes.IRETURN));
            }
        }
        return false;
    }

    public static boolean matches(ClassNode target) {
        if (target == null || !EVENT.equals(target.name)
            || !field(target, "type", "Lmezz/jei/api/ingredients/IIngredientType;")
            || !field(target, "runtime", "Lmezz/jei/api/runtime/IJeiRuntime;")
            || method(target, "getAllIngredients", "()Ljava/util/Collection;") == null
            || method(target, "afterPosted", "(Ldev/latvian/mods/kubejs/event/EventResult;)V") == null) {
            return false;
        }
        // Branch targets count instructions, excluding labels and frames.
        return operations(target, "hide", "(Ljava/lang/Object;)V").equals(List.of(
            "load 0", "functionLjava/util/function/Function;", "load 1",
            "java/util/function/Function.apply(Ljava/lang/Object;)Ljava/lang/Object;",
            "java/util/function/Predicate", "store 2", "load 0", "allIngredientsLjava/util/Collection;",
            "java/util/Collection.iterator()Ljava/util/Iterator;", "store 3", "load 3",
            "java/util/Iterator.hasNext()Z", Opcodes.IFEQ, 26, "load 3", "java/util/Iterator.next()Ljava/lang/Object;",
            "store 4", "load 2", "load 4", "java/util/function/Predicate.test(Ljava/lang/Object;)Z",
            Opcodes.IFEQ, 25, "load 0", "hiddenLjava/util/HashSet;", "load 4", "java/util/HashSet.add(Ljava/lang/Object;)Z",
            Opcodes.POP, Opcodes.GOTO, 10, Opcodes.RETURN));
    }

    /** KubeJS 26.1.2 takes a List snapshot and captures the wrapped predicate in slot 3. */
    public static boolean matchesRemoveEntries(ClassNode target) {
        return target != null && REMOVE_EVENT.equals(target.name)
            && field(target, "ingredientType", "Lmezz/jei/api/ingredients/IIngredientType;")
            && field(target, "runtime", "Lmezz/jei/api/runtime/IJeiRuntime;")
            && field(target, "allIngredients", "Ljava/util/List;")
            && field(target, "hidden", "Ljava/util/Collection;")
            && method(target, "afterPosted", "(Ldev/latvian/mods/kubejs/event/EventResult;)V") != null
            && operations(target, "remove", REMOVE_ARGS + "V").equals(List.of(
                "load 0", "typeL" + ENTRY_TYPE + ";", "load 1", "load 2",
                ENTRY_TYPE + ".wrapPredicate" + REMOVE_ARGS + "Ljava/lang/Object;",
                "java/util/function/Predicate", "store 3", "load 0", "allIngredientsLjava/util/List;",
                "java/util/List.iterator()Ljava/util/Iterator;", "store 4", "load 4",
                "java/util/Iterator.hasNext()Z", Opcodes.IFEQ, 27, "load 4", "java/util/Iterator.next()Ljava/lang/Object;",
                "store 5", "load 3", "load 5", "java/util/function/Predicate.test(Ljava/lang/Object;)Z",
                Opcodes.IFEQ, 26, "load 0", "hiddenLjava/util/Collection;", "load 5",
                "java/util/Collection.add(Ljava/lang/Object;)Z", Opcodes.POP, Opcodes.GOTO, 11, Opcodes.RETURN));
    }

    private static List<Object> operations(ClassNode target, String name, String descriptor) {
        MethodNode hide = method(target, name, descriptor);
        if (hide == null || !hide.tryCatchBlocks.isEmpty()) {
            return List.of();
        }
        List<AbstractInsnNode> code = new ArrayList<>();
        for (var op : hide.instructions) {
            if (op.getOpcode() >= 0) {
                code.add(op);
            }
        }
        List<Object> operations = new ArrayList<>();
        for (var op : code) {
            if (op instanceof VarInsnNode variable && op.getOpcode() == Opcodes.ALOAD) {
                operations.add("load " + variable.var);
            } else if (op instanceof VarInsnNode variable && op.getOpcode() == Opcodes.ASTORE) {
                operations.add("store " + variable.var);
            } else if (op instanceof MethodInsnNode call) {
                operations.add(call.owner + "." + call.name + call.desc);
            } else if (op instanceof FieldInsnNode field && op.getOpcode() == Opcodes.GETFIELD && target.name.equals(field.owner)) {
                operations.add(field.name + field.desc);
            } else if (op instanceof FieldInsnNode field && op.getOpcode() == Opcodes.PUTFIELD && target.name.equals(field.owner)) {
                operations.add("set " + field.name + field.desc);
            } else if (op instanceof TypeInsnNode type && op.getOpcode() == Opcodes.CHECKCAST) {
                operations.add(type.desc);
            } else if (op instanceof JumpInsnNode branch) {
                AbstractInsnNode destination = branch.label;
                while (destination != null && destination.getOpcode() < 0) {
                    destination = destination.getNext();
                }
                operations.add(op.getOpcode());
                operations.add(code.indexOf(destination));
            } else {
                operations.add(op.getOpcode());
            }
        }
        return operations;
    }

    private static boolean field(ClassNode owner, String name, String desc) {
        return owner.fields.stream().anyMatch(f -> name.equals(f.name) && desc.equals(f.desc)
            && (f.access & (Opcodes.ACC_FINAL | Opcodes.ACC_STATIC)) == Opcodes.ACC_FINAL);
    }

    private static MethodNode method(ClassNode owner, String name, String desc) {
        return owner.methods.stream().filter(m -> name.equals(m.name) && desc.equals(m.desc)
            && (m.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_STATIC)) == 0).findFirst().orElse(null);
    }
}

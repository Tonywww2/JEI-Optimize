package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;

/** Positive bytecode checks for optional integrations. Unknown shapes keep the original implementation. */
final class IntegrationContracts {
    static final String JOB_CATEGORY = "com.minecolonies.core.compatibility.jei.JobBasedRecipeCategory";
    private static final String EQUIPMENT = "com/minecolonies/api/equipment/registry/EquipmentTypeEntry";

    private IntegrationContracts() {}

    static boolean configuredJeiFiles(ClassNode provider, ClassNode adapter) {
        MethodNode list = find(provider, "getConfigurationsForMod", "(Lcom/mrcrayfish/configured/api/ModContext;)Ljava/util/Set;");
        MethodNode path = find(adapter, "getPath", "()Ljava/nio/file/Path;");
        String missingPath = "lambda$getPath$0", exception = "()Ljava/lang/IllegalStateException;";
        MethodNode missing = find(adapter, missingPath, exception);
        if (list == null || (list.access & Opcodes.ACC_STATIC) != 0 || path == null || missing == null) {
            return false;
        }
        List<AbstractInsnNode> getPath = instructions(path);
        if (getPath.size() != 8
            || !call(getPath.get(2), "net/mezzdev/config/api/schema/IConfigSchema", "getPath", "()Ljava/util/Optional;")
            || !reference(getPath.get(4), adapter.name, missingPath, exception)
            || !call(getPath.get(5), "java/util/Optional", "orElseThrow", "(Ljava/util/function/Supplier;)Ljava/lang/Object;")
            || instructions(missing).stream().noneMatch(op -> op instanceof LdcInsnNode message
                && "Config schema is inactive: %s".equals(message.cst))) {
            return false;
        }
        String stream = "java/util/stream/Stream";
        String function = "(Ljava/util/function/Function;)Ljava/util/stream/Stream;";
        List<AbstractInsnNode> code = instructions(list);
        int site = -1;
        for (int i = 0; i < code.size(); i++) {
            if (call(code.get(i), stream, "flatMap", function)) {
                if (site != -1) {
                    return false;
                }
                site = i;
            }
        }
        return site >= 3 && site + 2 < code.size()
            && reference(code.get(site - 3), "mezz/jei/api/runtime/config/IJeiConfigManager", "getConfigFiles", "()Ljava/util/Collection;")
            && call(code.get(site - 2), stream, "map", function)
            && reference(code.get(site - 1), "java/util/Collection", "stream", "()Ljava/util/stream/Stream;")
            && reference(code.get(site + 1), provider.name, "lambda$getConfigurationsForMod$0",
                "(Lmezz/jei/api/runtime/config/IJeiConfigFile;)Lcom/mrcrayfish/configured/impl/jei/JeiConfig;")
            && call(code.get(site + 2), stream, "map", function);
    }

    static boolean schemaDescription(ClassNode target) {
        MethodNode method = find(target, "getSchemaDescription",
            "(Lnet/mezzdev/config/schema/ConfigSchema;)Ljava/lang/String;");
        if (method == null || (method.access & Opcodes.ACC_STATIC) == 0) {
            return false;
        }
        int formats = 0;
        for (var op : method.instructions) {
            if (call(op, "java/lang/String", "formatted", "([Ljava/lang/Object;)Ljava/lang/String;")) {
                formats++;
            }
        }
        return formats == 1;
    }

    static boolean componentHash(ClassNode target) {
        String components = "[Lnet/minecraft/core/component/DataComponentType;";
        String lambda = "lambda$hashComponents$0";
        String descriptor = "(Ljava/util/List;Lnet/minecraft/world/item/ItemStack;)I";
        MethodNode factory = find(target, "hashComponents", "(" + components + ")Ljava/util/function/ToIntFunction;");
        MethodNode body = find(target, lambda, descriptor);
        int flags = Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC;
        if (factory == null || target.name == null || (factory.access & Opcodes.ACC_STATIC) == 0
            || body == null || (body.access & flags) != flags || !body.tryCatchBlocks.isEmpty()) {
            return false;
        }
        List<AbstractInsnNode> init = instructions(factory);
        List<AbstractInsnNode> code = instructions(body);
        String stream = "java/util/stream/Stream";
        return init.size() == 6 && local(init.get(0), Opcodes.ALOAD, 0)
            && call(init.get(1), "java/util/Arrays", "asList", "([Ljava/lang/Object;)Ljava/util/List;")
            && local(init.get(2), Opcodes.ASTORE, 1) && local(init.get(3), Opcodes.ALOAD, 1)
            && reference(init.get(4), target.name, lambda, descriptor)
            && init.get(5).getOpcode() == Opcodes.ARETURN
            && code.size() == 13 && local(code.get(0), Opcodes.ALOAD, 0)
            && call(code.get(1), "java/util/List", "stream", "()Ljava/util/stream/Stream;")
            && local(code.get(2), Opcodes.ALOAD, 1) && code.get(3).getOpcode() == Opcodes.DUP
            && call(code.get(4), "java/util/Objects", "requireNonNull", "(Ljava/lang/Object;)Ljava/lang/Object;")
            && code.get(5).getOpcode() == Opcodes.POP
            && reference(code.get(6), "net/minecraft/core/component/DataComponentHolder", "get",
                "(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;")
            && call(code.get(7), stream, "map", "(Ljava/util/function/Function;)Ljava/util/stream/Stream;")
            && reference(code.get(8), "java/util/Objects", "nonNull", "(Ljava/lang/Object;)Z")
            && call(code.get(9), stream, "filter", "(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;")
            && call(code.get(10), stream, "toArray", "()[Ljava/lang/Object;")
            && call(code.get(11), "java/util/Arrays", "hashCode", "([Ljava/lang/Object;)I")
            && code.get(12).getOpcode() == Opcodes.IRETURN;
    }

    private static boolean reference(AbstractInsnNode node, String owner, String name, String desc) {
        return node instanceof InvokeDynamicInsnNode lambda
            && "java/lang/invoke/LambdaMetafactory".equals(lambda.bsm.getOwner())
            && "metafactory".equals(lambda.bsm.getName())
            && lambda.bsmArgs.length == 3 && lambda.bsmArgs[1] instanceof Handle impl
            && owner.equals(impl.getOwner()) && name.equals(impl.getName()) && desc.equals(impl.getDesc());
    }

    static boolean jobTools(ClassNode plugin, ClassNode category) {
        MethodNode register = find(plugin, "addJobBasedRecipes", "(Ljava/util/Map;Ljava/util/List;"
            + "Lcom/minecolonies/core/compatibility/jei/JobBasedRecipeCategory;Ljava/util/function/BiConsumer;"
            + "Lnet/minecraft/world/level/Level;)V");
        MethodNode slot = find(category, "addToolSlot", "(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;"
            + "L" + EQUIPMENT + ";IIZ)V");
        if (register == null || slot == null || ((register.access | slot.access) & Opcodes.ACC_STATIC) != 0) {
            return false;
        }
        int submissions = 0;
        for (AbstractInsnNode node : register.instructions) {
            if (call(node, "java/util/function/BiConsumer", "accept", "(Ljava/lang/Object;Ljava/lang/Object;)V")) {
                submissions++;
            }
        }
        if (submissions != 1) {
            return false;
        }
        // Check the actual filter and ordering functions. A different stream must never get a cached result.
        List<AbstractInsnNode> code = instructions(slot);
        String stream = "java/util/stream/Stream";
        int fetch = -1;
        int terminal = -1;
        for (int i = 0; i < code.size(); i++) {
            if (call(code.get(i), stream, "filter", "(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;")
                && (fetch < 0 || i != fetch + 7)) {
                return false;
            }
            if (call(code.get(i), "com/minecolonies/api/compatibility/ICompatibilityManager", "getListOfAllItems",
                "()Ljava/util/List;")) {
                if (fetch >= 0) {
                    return false;
                }
                fetch = i;
            } else if (call(code.get(i), stream, "toList", "()Ljava/util/List;")) {
                if (terminal >= 0) {
                    return false;
                }
                terminal = i;
            }
        }
        return fetch >= 0 && terminal == fetch + 15
            && call(code.get(fetch + 1), "java/util/List", "stream", "()Ljava/util/stream/Stream;")
            && equipmentReference(code, fetch + 2, "checkIsEquipment", "Z")
            && call(code.get(fetch + 7), stream, "filter", "(Ljava/util/function/Predicate;)Ljava/util/stream/Stream;")
            && equipmentReference(code, fetch + 8, "getMiningLevel", "I")
            && call(code.get(fetch + 13), "java/util/Comparator", "comparing", "(Ljava/util/function/Function;)Ljava/util/Comparator;")
            && call(code.get(fetch + 14), stream, "sorted", "(Ljava/util/Comparator;)Ljava/util/stream/Stream;");
    }

    private static boolean equipmentReference(List<AbstractInsnNode> code, int index, String name, String result) {
        return local(code.get(index), Opcodes.ALOAD, 2)
            && code.get(index + 1).getOpcode() == Opcodes.DUP
            && call(code.get(index + 2), "java/util/Objects", "requireNonNull", "(Ljava/lang/Object;)Ljava/lang/Object;")
            && code.get(index + 3).getOpcode() == Opcodes.POP
            && code.get(index + 4) instanceof InvokeDynamicInsnNode lambda
            && lambda.bsmArgs.length >= 2 && lambda.bsmArgs[1] instanceof Handle impl
            && EQUIPMENT.equals(impl.getOwner()) && name.equals(impl.getName())
            && impl.getDesc().equals("(Lnet/minecraft/world/item/ItemStack;)" + result);
    }

    static boolean storageNamespace(ClassNode target) {
        String holder = "net/minecraft/world/item/crafting/RecipeHolder";
        MethodNode method = find(target, "isBaseStorageRecipe", "(L" + holder + ";)Z");
        if (method == null || (method.access & Opcodes.ACC_STATIC) == 0) {
            return false;
        }
        List<AbstractInsnNode> code = instructions(method);
        // Require the unconditional namespace test on argument zero and a direct false return on mismatch.
        if (code.size() < 16 || !local(code.get(0), Opcodes.ALOAD, 0)
            || !call(code.get(1), holder, "value", "()Lnet/minecraft/world/item/crafting/Recipe;")
            || !(code.get(2) instanceof TypeInsnNode cast && cast.getOpcode() == Opcodes.CHECKCAST
                && "net/minecraft/world/item/crafting/CraftingRecipe".equals(cast.desc))
            || !local(code.get(3), Opcodes.ASTORE, 1) || !local(code.get(4), Opcodes.ALOAD, 1)
            || !call(code.get(5),
                "net/p3pp3rf1y/sophisticatedcore/compat/recipeviewers/common/ClientRecipeHelper", "getResultItem",
                "(Lnet/minecraft/world/item/crafting/Recipe;)Lnet/minecraft/world/item/ItemStack;")
            || !local(code.get(6), Opcodes.ASTORE, 2) || !local(code.get(7), Opcodes.ALOAD, 0)
            || !call(code.get(8), holder, "id", "()Lnet/minecraft/resources/ResourceKey;")
            || !call(code.get(9), "net/minecraft/resources/ResourceKey", "identifier", "()Lnet/minecraft/resources/Identifier;")
            || !call(code.get(10), "net/minecraft/resources/Identifier", "getNamespace", "()Ljava/lang/String;")
            || !(code.get(11) instanceof LdcInsnNode literal && "sophisticatedstorage".equals(literal.cst))
            || !call(code.get(12), "java/lang/String", "equals", "(Ljava/lang/Object;)Z")
            || !(code.get(13) instanceof JumpInsnNode test && test.getOpcode() == Opcodes.IFEQ)) {
            return false;
        }
        AbstractInsnNode value = next(test.label);
        AbstractInsnNode exit = next(value);
        return value != null && value.getOpcode() == Opcodes.ICONST_0 && exit != null && exit.getOpcode() == Opcodes.IRETURN;
    }

    private static AbstractInsnNode next(AbstractInsnNode node) {
        while (node != null && (node = node.getNext()) != null && node.getOpcode() < 0) {
            // Ignore labels, line numbers and verifier frames.
        }
        return node;
    }

    private static List<AbstractInsnNode> instructions(MethodNode method) {
        List<AbstractInsnNode> code = new ArrayList<>();
        for (AbstractInsnNode node : method.instructions) {
            if (node.getOpcode() >= 0) {
                code.add(node);
            }
        }
        return code;
    }

    private static MethodNode find(ClassNode target, String name, String descriptor) {
        if (target != null) {
            for (MethodNode method : target.methods) {
                if (method.name.equals(name) && method.desc.equals(descriptor)) {
                    return method;
                }
            }
        }
        return null;
    }

    private static boolean local(AbstractInsnNode node, int opcode, int slot) {
        return node instanceof VarInsnNode arg && arg.getOpcode() == opcode && arg.var == slot;
    }

    private static boolean call(AbstractInsnNode node, String owner, String name, String descriptor) {
        return node instanceof MethodInsnNode call && owner.equals(call.owner)
            && name.equals(call.name) && descriptor.equals(call.desc);
    }
}

package com.tonywww.jeioptimize.platform.jei.selection;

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

/** Checks JEI's inner loop and the actual default stack construction path independently. */
public final class GrindstoneCandidateContract {
    private static final String MAKER = "mezz/jei/library/plugins/vanilla/grindstone/GrindstoneRecipeMaker";
    private static final String HELPER = "Lmezz/jei/common/platform/IPlatformRecipeHelper;";
    private static final String ITEM = "net/minecraft/world/item/Item";
    private static final String STACK = ITEM + "Stack";
    private static final String BLOCK = "net/minecraft/world/item/BlockItem";
    private static final String LIKE = "Lnet/minecraft/world/level/ItemLike;";
    private static final String TAG = "Lnet/minecraft/nbt/CompoundTag;";
    private static final String CHECK = "(L" + STACK + ";)Z";
    private static final String DISENCHANT = "(" + HELPER + "Lnet/minecraft/world/inventory/GrindstoneMenu;)Ljava/util/stream/Stream;";
    public static final String METHOD = "getDisenchantRecipes" + DISENCHANT;
    private static volatile boolean itemSafe;
    private static volatile boolean blockSafe;
    private static volatile boolean stackSafe;

    private GrindstoneCandidateContract() {}

    public static boolean stableDefaults() {
        return itemSafe && blockSafe && stackSafe;
    }

    static boolean supports(ClassNode target) {
        if (target == null || !MAKER.equals(target.name)) {
            return false;
        }
        MethodNode method = method(target, "getDisenchantRecipes", DISENCHANT);
        if (method == null || (method.access & Opcodes.ACC_STATIC) == 0 || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        List<AbstractInsnNode> instructions = new ArrayList<>();
        int loops = 0;
        int iterator = -1;
        int tests = 0;
        int returns = 0;
        for (AbstractInsnNode node : method.instructions) {
            if (node.getOpcode() < 0) {
                continue;
            }
            if (node instanceof MethodInsnNode call) {
                if (call.owner.equals("java/util/List") && call.name.equals("iterator") && ++loops == 2) {
                    iterator = instructions.size();
                }
                if (call.owner.equals(STACK) && matches(call.name, "isEnchantable", "m_41792_") && call.desc.equals("()Z")) {
                    tests++;
                }
            }
            if (node.getOpcode() == Opcodes.ARETURN) {
                returns++;
            }
            instructions.add(node);
        }
        // Each item is consumed exactly once before the one predicate. @Local slots are part of this ABI.
        int i = iterator;
        return i > 0 && i + 17 < instructions.size() && tests == 1 && returns == 1
            && local(instructions.get(i - 1), Opcodes.ALOAD, 5)
            && local(instructions.get(i + 1), Opcodes.ASTORE, 11)
            && local(instructions.get(i + 2), Opcodes.ALOAD, 11)
            && call(instructions.get(i + 3), "java/util/Iterator", "hasNext", "()Z")
            && instructions.get(i + 4).getOpcode() == Opcodes.IFEQ
            && local(instructions.get(i + 5), Opcodes.ALOAD, 11)
            && call(instructions.get(i + 6), "java/util/Iterator", "next", "()Ljava/lang/Object;")
            && instructions.get(i + 7) instanceof TypeInsnNode type && type.desc.equals(ITEM)
            && local(instructions.get(i + 8), Opcodes.ASTORE, 12)
            && instructions.get(i + 9) instanceof TypeInsnNode stack && stack.desc.equals(STACK)
            && instructions.get(i + 10).getOpcode() == Opcodes.DUP
            && local(instructions.get(i + 11), Opcodes.ALOAD, 12)
            && call(instructions.get(i + 12), STACK, "<init>", "(" + LIKE + ")V")
            && local(instructions.get(i + 13), Opcodes.ASTORE, 13)
            && local(instructions.get(i + 14), Opcodes.ALOAD, 13)
            && instructions.get(i + 15) instanceof MethodInsnNode test && test.owner.equals(STACK)
            && matches(test.name, "isEnchantable", "m_41792_") && test.desc.equals("()Z")
            && instructions.get(i + 16) instanceof org.objectweb.asm.tree.JumpInsnNode branch
            && branch.getOpcode() == Opcodes.IFEQ && nextCode(branch.label) == instructions.get(i + 2);
    }

    /** Empty low-priority mixin observes the final transformed classes. Unknown callbacks disable skipping. */
    static void inspectStack(ClassNode owner, Function<String, ClassNode> resolver) {
        try {
            switch (owner.name) {
                case ITEM -> itemSafe = plainItem(owner, resolver);
                case BLOCK -> blockSafe = inheritsItem(owner);
                case STACK -> stackSafe = plainStack(owner, resolver);
                default -> { }
            }
        } catch (RuntimeException | LinkageError ignored) {
            stackSafe = false;
            itemSafe = false;
            blockSafe = false;
        }
    }

    private static boolean inheritsItem(ClassNode owner) {
        return ITEM.equals(owner.superName) && owner.methods.stream().noneMatch(m ->
            matches(m.name, "asItem", "m_5456_") || matches(m.name, "isEnchantable", "m_8120_")
                || matches(m.name, "canBeDepleted", "m_41465_") || m.name.equals("isDamageable")
                || m.name.equals("getMaxStackSize") || m.name.equals("initCapabilities")
                || m.name.equals("portlib$defaultTag"));
    }

    private static boolean plainItem(ClassNode item, Function<String, ClassNode> resolver) {
        ClassNode extension = resolver.apply("net.minecraftforge.common.extensions.IForgeItem");
        return extension != null
            && calls(method(extension, "self", "()L" + ITEM + ";"))
            && method(item, "isDamageable", CHECK) == null
            && method(item, "getMaxStackSize", "(L" + STACK + ";)I") == null
            && calls(method(item, "asItem", "()L" + ITEM + ";", "m_5456_"))
            && calls(method(item, "canBeDepleted", "()Z", "m_41465_"))
            && calls(method(item, "getMaxStackSize", "()I", "m_41459_"))
            && calls(method(item, "isEnchantable", CHECK, "m_8120_"), "Item.getMaxStackSize", "Item.isDamageable")
            && calls(method(extension, "isDamageable", CHECK), "IForgeItem.self", "Item.canBeDepleted")
            && calls(method(extension, "getMaxStackSize", "(L" + STACK + ";)I"), "IForgeItem.self", "Item.getMaxStackSize")
            && (method(item, "portlib$defaultTag", "()" + TAG) == null
                || calls(method(item, "portlib$defaultTag", "()" + TAG)));
    }

    private static boolean plainStack(ClassNode stack, Function<String, ClassNode> resolver) {
        MethodNode constructor = method(stack, "<init>", "(" + LIKE + "I" + TAG + ")V");
        if (constructor == null || !lazyProvider(resolver.apply("net.minecraftforge.common.capabilities.CapabilityProvider"))
            || !calls(method(stack, "<init>", "(" + LIKE + ")V"), "ItemStack.<init>")
            || !calls(method(stack, "<init>", "(" + LIKE + "I)V"), "ItemStack.<init>")
            || !calls(method(stack, "getItem", "()L" + ITEM + ";", "m_41720_"), "ItemStack.isEmpty", "Holder$Reference.get")
            || !calls(method(stack, "isEmpty", "()Z", "m_41619_"), "Holder$Reference.get")
            || !calls(method(stack, "isEnchantable", "()Z", "m_41792_"),
                "ItemStack.getItem", "Item.isEnchantable", "ItemStack.isEnchanted")
            || !calls(method(stack, "forgeInit", "()V"), "ItemStack.gatherCapabilities", "ItemStack.deserializeCaps")) {
            return false;
        }
        var init = new ArrayList<>(List.of("CapabilityProvider.<init>", "ItemLike.asItem", "ItemLike.asItem",
            "IForgeRegistry.getDelegateOrThrow", "ItemStack.forgeInit", "Item.isDamageable",
            "ItemStack.getDamageValue", "ItemStack.setDamageValue"));
        if (calls(constructor, init.toArray(String[]::new))) {
            return true;
        }
        // A known backport adds a per-stack local component map. Defaults with a tag never qualify.
        for (AbstractInsnNode node : constructor.instructions) {
            if (node instanceof MethodInsnNode invoke && invoke.owner.equals(STACK)
                && invoke.name.startsWith("handler$") && invoke.name.endsWith("$init")
                && invoke.desc.equals("(Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;)V")) {
                init.add("CallbackInfo.<init>");
                init.add("ItemStack." + invoke.name);
                if (!portInitializer(method(stack, invoke.name, invoke.desc), resolver)) {
                    return false;
                }
            }
        }
        return calls(constructor, init.toArray(String[]::new));
    }

    private static boolean lazyProvider(ClassNode provider) {
        if (provider == null || !calls(method(provider, "<init>", "(Ljava/lang/Class;Z)V"), "Object.<init>")) {
            return false;
        }
        // The lazy branch must return without invoking any provider, event bus or attachment hook.
        MethodNode gather = method(provider, "gatherCapabilities", "(Ljava/util/function/Supplier;)V");
        if (gather == null || !gather.tryCatchBlocks.isEmpty()) {
            return false;
        }
        var fields = new ArrayList<String>();
        for (var op : gather.instructions) {
            if (op.getOpcode() == Opcodes.RETURN) {
                return fields.equals(List.of("isLazy", "initialized", "lazyParentSupplier"));
            }
            if (op instanceof MethodInsnNode || op instanceof InvokeDynamicInsnNode indy
                && !indy.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory")) {
                return false;
            }
            if (op instanceof FieldInsnNode field) {
                fields.add(field.name);
            }
        }
        return false;
    }

    private static boolean portInitializer(MethodNode init, Function<String, ClassNode> resolver) {
        ClassNode map = resolver.apply("org.mesdag.portlib.diff.component.PortPatchedDataComponentMap");
        ClassNode portItem = resolver.apply("org.mesdag.portlib.diff.IPortItem");
        return map != null && portItem != null
            && calls(init, "Holder$Reference.value", "PortPatchedDataComponentMap.<init>", "ItemStack.getItem",
                "IPortItem.of", "IPortItem.portlib$defaultTag", "ItemStack.getOrCreateTag", "CompoundTag.merge")
            && calls(method(portItem, "of", "(L" + ITEM + ";)L" + portItem.name + ";"))
            && calls(method(map, "<init>", "(L" + ITEM + ";)V"), "Object.<init>", "IPortItem.of",
                "Reference2ObjectArrayMap.<init>");
    }

    private static boolean calls(MethodNode method, String... expected) {
        if (method == null || !method.tryCatchBlocks.isEmpty()) {
            return false;
        }
        int index = 0;
        for (var instruction : method.instructions) {
            if (instruction instanceof MethodInsnNode m) {
                String actual = m.owner.substring(m.owner.lastIndexOf('/') + 1) + "." + mapped(m.name);
                if (index == expected.length || !expected[index++].equals(actual)) {
                    return false;
                }
            } else if (instruction instanceof InvokeDynamicInsnNode indy
                && !(method.name.equals("forgeInit") && indy.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory"))) {
                return false;
            } else if (instruction instanceof FieldInsnNode field && (field.getOpcode() == Opcodes.PUTSTATIC
                || field.getOpcode() == Opcodes.PUTFIELD && !method.name.equals("<init>") && !method.name.startsWith("handler$"))) {
                return false;
            }
        }
        return index == expected.length;
    }

    private static String mapped(String name) {
        return switch (name) {
            case "m_41465_" -> "canBeDepleted";
            case "m_41459_" -> "getMaxStackSize";
            case "m_5456_" -> "asItem";
            case "m_41720_" -> "getItem";
            case "m_41619_" -> "isEmpty";
            case "m_8120_" -> "isEnchantable";
            case "m_41793_" -> "isEnchanted";
            case "m_41773_" -> "getDamageValue";
            case "m_41721_" -> "setDamageValue";
            case "m_203334_" -> "value";
            case "m_41784_" -> "getOrCreateTag";
            case "m_128391_" -> "merge";
            default -> name;
        };
    }

    private static MethodNode method(ClassNode type, String name, String desc, String... alternatives) {
        for (MethodNode method : type.methods) {
            if (method.desc.equals(desc) && (method.name.equals(name) || matches(method.name, alternatives))) {
                return method;
            }
        }
        return null;
    }

    private static boolean matches(String actual, String... names) {
        for (String name : names) {
            if (actual.equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static boolean call(AbstractInsnNode node, String owner, String name, String desc) {
        return node instanceof MethodInsnNode m && m.owner.equals(owner) && m.name.equals(name) && m.desc.equals(desc);
    }

    private static boolean local(AbstractInsnNode node, int op, int index) {
        return node instanceof VarInsnNode v && v.getOpcode() == op && v.var == index;
    }

    private static AbstractInsnNode nextCode(AbstractInsnNode node) {
        while (node != null && node.getOpcode() < 0) {
            node = node.getNext();
        }
        return node;
    }
}

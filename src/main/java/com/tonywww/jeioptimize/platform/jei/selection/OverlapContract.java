package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;

import static org.objectweb.asm.Opcodes.*;

/** Refuse unknown normalization rules or local layouts before enabling the optional callbacks. */
final class OverlapContract {
    private static final String CONFIG = "Lmezz/jei/common/config/IIngredientFilterConfig;";
    private static final String HELPER = "Lmezz/jei/api/helpers/IModIdHelper;";
    private static final String ELEMENT = "Lmezz/jei/gui/ingredients/IListElementInfo;";
    private static final String COLLECTION = ")Ljava/util/Collection;";
    private static final String SHORT_NAMES = "(Ljava/lang/String;)Ljava/util/List;";

    private OverlapContract() {}

    static boolean supportsDisplayNames(ClassNode translator) {
        if (translator == null) {
            return false;
        }
        MethodNode lower = method(translator, "toLowercaseWithLocale", "(Ljava/lang/String;)Ljava/lang/String;");
        if (lower == null || !isStatic(lower)) {
            return false;
        }
        int calls = 0;
        for (AbstractInsnNode instruction : lower.instructions) {
            if (instruction instanceof MethodInsnNode call && call.getOpcode() == INVOKEVIRTUAL
                && call.owner.equals("java/lang/String") && call.name.equals("toLowerCase")
                && call.desc.equals("(Ljava/util/Locale;)Ljava/lang/String;")) {
                calls++;
            }
        }
        return calls == 1;
    }

    static boolean canReadQuery(ClassNode filter) {
        MethodNode query = method(filter, "getIngredientListUncached", "(Ljava/lang/String;)Ljava/util/stream/Stream;");
        if (query == null || isStatic(query)) {
            return false;
        }
        int calls = 0;
        for (AbstractInsnNode node : query.instructions) {
            if (node instanceof VarInsnNode var && var.var < 2 && node.getOpcode() >= ISTORE && node.getOpcode() <= ASTORE) {
                return false;
            }
            if (node instanceof MethodInsnNode call && call.owner.equals("java/util/stream/Stream")
                && call.name.equals("sorted") && call.desc.equals("(Ljava/util/Comparator;)Ljava/util/stream/Stream;")) {
                calls++;
            }
        }
        return calls == 1;
    }

    static boolean supports(ClassNode parser, ClassNode info) {
        if (parser == null || info == null) {
            return false;
        }
        MethodNode id = method(parser, "lambda$new$6", "(" + ELEMENT + COLLECTION);
        MethodNode tooltip = method(info, "getTooltipStrings",
            "(" + CONFIG + "Lmezz/jei/api/runtime/IIngredientManager;)Ljava/util/Set;");
        if (id == null || !isStatic(id) || tooltip == null || isStatic(tooltip)) {
            return false;
        }
        for (AbstractInsnNode node : tooltip.instructions) {
            if (slot(node, ASTORE, 0)) {
                return false;
            }
        }
        boolean modern = method(info, "getShortModNames", SHORT_NAMES) != null;
        ClassNode owner = modern ? info : parser;
        return method(modern ? parser : info, "getShortModNames", SHORT_NAMES) == null
            && pattern(owner, "MOD_NAME_SEPARATOR_PATTERN", "(?=[A-Z_-])|\\s+")
            && abbreviations(owner);
    }

    /** Some optimized distributions reuse slot zero. Never capture locals on those builds. */
    static boolean supportsNames(ClassNode parser, ClassNode info) {
        if (parser == null || info == null) {
            return false;
        }
        MethodNode modern = method(info, "getModNames", "(" + CONFIG + COLLECTION);
        MethodNode legacy = method(parser, "lambda$new$1", "(" + CONFIG + ELEMENT + COLLECTION);
        MethodNode aliases = method(parser, "lambda$new$1", "(" + CONFIG + HELPER + ELEMENT + COLLECTION);
        boolean root = modern != null;
        ClassNode owner = root ? info : parser;
        MethodNode names = root ? modern : aliases != null ? aliases : legacy;
        // On newer builds the old parser lambda just delegates to the element.
        if (root && (aliases != null || firstIterator(legacy) != null)
            || !root && legacy != null && aliases != null) {
            return false;
        }
        return names != null && isStatic(names) != root
            && pattern(owner, root ? "WHITESPACE_PATTERN" : "SPACE_PATTERN", root ? "\\s+" : "\\s")
            && normalization(names, root);
    }

    private static boolean abbreviations(ClassNode owner) {
        MethodNode shortNames = method(owner, "getShortModNames", SHORT_NAMES);
        MethodNode initials = method(owner, "combineFirstLetters", "([Ljava/lang/String;I)Ljava/lang/String;");
        if (shortNames == null || initials == null || !isStatic(shortNames) || !isStatic(initials)) {
            return false;
        }
        List<String> operations = new ArrayList<>();
        for (AbstractInsnNode node : shortNames.instructions) {
            if (node instanceof FieldInsnNode field) {
                boolean empty = field.owner.equals("java/util/Collections") && field.name.equals("EMPTY_LIST");
                operations.add(empty ? "of" : field.name);
            } else if (node instanceof MethodInsnNode call) {
                operations.add(call.name);
            } else if (node.getOpcode() == ICONST_1 || node.getOpcode() == ICONST_2) {
                operations.add(node.getOpcode() == ICONST_1 ? "1" : "2");
            } else if (node.getOpcode() == IF_ICMPGT) {
                operations.add(">");
            }
        }
        if (!operations.equals(List.of("MOD_NAME_SEPARATOR_PATTERN", "split", "1", ">", "of",
            "1", "combineFirstLetters", "2", "combineFirstLetters", "of"))) {
            return false;
        }
        operations.clear();
        for (AbstractInsnNode node : initials.instructions) {
            if (node instanceof MethodInsnNode call) {
                operations.add(call.owner + "." + call.name);
            }
        }
        return operations.equals(List.of("java/lang/StringBuilder.<init>", "java/lang/String.length",
            "java/lang/Math.min", "java/lang/StringBuilder.append", "java/lang/StringBuilder.toString"));
    }

    private static boolean normalization(MethodNode method, boolean root) {
        AbstractInsnNode iterator = firstIterator(method);
        int names = Type.getArgumentTypes(method.desc).length + (isStatic(method) ? 0 : 1);
        AbstractInsnNode loadNames = previous(iterator);
        AbstractInsnNode storeResult = previous(loadNames);
        if (!slot(loadNames, ALOAD, names) || !slot(storeResult, ASTORE, names + 1)
            || !(previous(storeResult) instanceof MethodInsnNode init)
            || !init.owner.equals("java/util/HashSet") || !init.name.equals("<init>") || !init.desc.equals("()V")) {
            return false;
        }
        for (AbstractInsnNode node = method.instructions.getFirst(); node != iterator; node = node.getNext()) {
            if (node instanceof VarInsnNode var && var.var < names && node.getOpcode() >= ISTORE && node.getOpcode() <= ASTORE) {
                return false;
            }
        }
        // The entire tail is replaced on a hit. Extra callbacks or a changed locale must opt out.
        List<String> operations = new ArrayList<>();
        for (AbstractInsnNode node = iterator; node != null; node = node.getNext()) {
            if (node instanceof MethodInsnNode call) {
                operations.add(call.owner + "." + call.name);
            } else if (node instanceof FieldInsnNode field) {
                operations.add(field.name);
            } else if (node instanceof LdcInsnNode constant) {
                operations.add(String.valueOf(constant.cst));
            } else if (node.getOpcode() == ARETURN && slot(previous(node), ALOAD, names + 1)) {
                operations.add("return");
            } else if (node.getOpcode() == INVOKEDYNAMIC) {
                return false;
            }
        }
        List<String> expected = new ArrayList<>(List.of("java/util/Set.iterator",
            "java/util/Iterator.hasNext", "java/util/Iterator.next"));
        if (root) {
            expected.add("ROOT");
        }
        expected.addAll(List.of("java/lang/String.toLowerCase", root ? "WHITESPACE_PATTERN" : "SPACE_PATTERN",
            "java/util/regex/Pattern.matcher", "", "java/util/regex/Matcher.replaceAll", "java/util/Set.add", "return"));
        return operations.equals(expected);
    }

    private static AbstractInsnNode firstIterator(MethodNode method) {
        if (method != null) {
            for (AbstractInsnNode node : method.instructions) {
                if (node instanceof MethodInsnNode call && call.owner.equals("java/util/Set") && call.name.equals("iterator")) {
                    return node;
                }
            }
        }
        return null;
    }

    private static boolean pattern(ClassNode type, String name, String regex) {
        MethodNode initializer = method(type, "<clinit>", "()V");
        if (initializer != null) {
            for (AbstractInsnNode node : initializer.instructions) {
                if (node instanceof FieldInsnNode field && field.getOpcode() == PUTSTATIC && field.name.equals(name)
                    && previous(node) instanceof MethodInsnNode compile && compile.name.equals("compile")
                    && previous(compile) instanceof LdcInsnNode literal && regex.equals(literal.cst)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static AbstractInsnNode previous(AbstractInsnNode node) {
        if (node == null) {
            return null;
        }
        do {
            node = node.getPrevious();
        } while (node != null && node.getOpcode() < 0);
        return node;
    }

    private static boolean slot(AbstractInsnNode node, int opcode, int slot) {
        return node instanceof VarInsnNode var && var.getOpcode() == opcode && var.var == slot;
    }

    private static boolean isStatic(MethodNode method) {
        return (method.access & ACC_STATIC) != 0;
    }

    private static MethodNode method(ClassNode type, String name, String desc) {
        for (MethodNode method : type.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)) {
                return method;
            }
        }
        return null;
    }
}

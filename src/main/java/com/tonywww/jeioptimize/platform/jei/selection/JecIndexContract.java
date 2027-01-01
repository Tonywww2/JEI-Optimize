package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Require an opaque value and exactly three observable tree calls before selecting the JEC adapter. */
public final class JecIndexContract {
    private static final String STORAGE = "me/towdium/jecharacters/JechSearchStorage";
    private static final String TREE = "dev/vfyjxf/phonin/search/TreeSearcher";
    private static final String PUT = "(Ljava/lang/String;Ljava/lang/Object;)V";
    private static final String SEARCH = "(Ljava/lang/String;)Ljava/util/List;";

    private JecIndexContract() {}

    public static boolean supports(ClassNode storage, Function<String, ClassNode> resolve) {
        if (storage == null || !STORAGE.equals(storage.name) || storage.methods.size() != 5
            || !immutableField(storage, "tree", "L" + TREE + ";")) return false;
        var put = body(storage, "put", PUT);
        var all = body(storage, "getAllElements", "(Ljava/util/function/Consumer;)V");
        var search = body(storage, "getSearchResults", "(Ljava/lang/String;Ljava/util/function/Consumer;)V");
        if (put.size() != 21 || all.size() != 7 || search.size() != 13
            || !read(put.get(9), STORAGE, "tree") || !load(put.get(10), 1) || !load(put.get(11), 2)
            || !invoke(put.get(12), TREE, "put", PUT) || !read(all.get(2), STORAGE, "tree")
            || !invoke(all.get(4), TREE, "search", SEARCH) || !read(search.get(8), STORAGE, "tree")
            || !invoke(search.get(10), TREE, "search", SEARCH)) return false;
        int reads = 0;
        for (var method : storage.methods) {
            for (var op : method.instructions) {
                if (op instanceof FieldInsnNode field && field.owner.equals(STORAGE) && field.name.equals("tree")) {
                    if (field.getOpcode() == Opcodes.GETFIELD) reads++;
                    else if (!method.name.equals("<init>")) return false;
                }
            }
        }
        if (reads != 3) return false;

        var tree = resolve.apply(TREE.replace('/', '.'));
        if (tree == null || !TREE.equals(tree.name) || (tree.access & Opcodes.ACC_FINAL) == 0
            || !immutableField(tree, "objects", "Ljava/util/List;")
            || !immutableField(tree, "engine", "Ldev/vfyjxf/phonin/PhonInEngine;")
            || !immutableField(tree, "mode", "Ldev/vfyjxf/phonin/MatchMode;")) return false;
        var insert = body(tree, "put", PUT);
        if (insert.size() != 59 || !read(insert.get(42), TREE, "objects") || !load(insert.get(43), 2)
            || !invoke(insert.get(44), "java/util/List", "add", "(Ljava/lang/Object;)Z")) return false;
        // The opaque JEI Entry must have exactly one use. Never move a getter, config read,
        // user callback or lookup in the engine to the worker.
        List<String> calls = new ArrayList<>();
        for (var op : insert) {
            if (op instanceof VarInsnNode local && local.var == 2 && op != insert.get(43)) return false;
            if (op instanceof FieldInsnNode field && "engine".equals(field.name)) return false;
            if (op instanceof MethodInsnNode call) calls.add(call.owner + "." + call.name);
        }
        String locks = "java/util/concurrent/locks/ReentrantReadWriteLock";
        return calls.equals(List.of("java/util/Objects.requireNonNull", locks + ".writeLock",
            locks + "$WriteLock.lock", "dev/vfyjxf/phonin/search/Compressor.put", "java/util/List.size",
            "dev/vfyjxf/phonin/search/Compressor.size", "java/lang/Math.max",
            "dev/vfyjxf/phonin/search/CodepointTrie.insert", "java/util/List.add",
            locks + ".writeLock", locks + "$WriteLock.unlock", locks + ".writeLock", locks + "$WriteLock.unlock"));
    }

    private static boolean immutableField(ClassNode type, String name, String desc) {
        return type.fields.stream().anyMatch(field -> field.name.equals(name) && field.desc.equals(desc)
            && (field.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL))
                == (Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL));
    }

    private static boolean invoke(AbstractInsnNode op, String owner, String name, String desc) {
        return op instanceof MethodInsnNode target && target.owner.equals(owner)
            && target.name.equals(name) && target.desc.equals(desc);
    }

    private static boolean load(AbstractInsnNode op, int slot) {
        return op.getOpcode() == Opcodes.ALOAD && op instanceof VarInsnNode local && local.var == slot;
    }

    private static boolean read(AbstractInsnNode op, String owner, String name) {
        return op.getOpcode() == Opcodes.GETFIELD && op instanceof FieldInsnNode field
            && field.owner.equals(owner) && field.name.equals(name);
    }

    private static List<AbstractInsnNode> body(ClassNode type, String name, String desc) {
        for (var method : type.methods) {
            if (name.equals(method.name) && desc.equals(method.desc)
                && (method.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC)) == Opcodes.ACC_PUBLIC) {
                var body = new ArrayList<AbstractInsnNode>();
                for (var op : method.instructions) if (op.getOpcode() >= 0) body.add(op);
                return body;
            }
        }
        return List.of();
    }
}

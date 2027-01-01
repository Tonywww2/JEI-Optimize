package com.tonywww.jeioptimize.platform.jei.selection;

import com.tonywww.jeioptimize.core.recipe.TemporaryRecipeUids;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.zip.ZipFile;

public final class TooltipTemporaryRecipeUidTest {
    private TooltipTemporaryRecipeUidTest() {}

    public static void verify(ZipFile archive, boolean expected) {
        verifyRows();
        var classes = new HashMap<String, ClassNode>();
        Function<String, ClassNode> read = name -> classes.computeIfAbsent(name, key -> {
            var entry = archive.getEntry(key.replace('.', '/') + ".class");
            if (entry == null) return null;
            try (var input = archive.getInputStream(entry)) {
                var node = new ClassNode();
                new ClassReader(input).accept(node, 0);
                return node;
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        });
        check(TemporaryRecipeUidContract.supports(read) == expected, "wrong UID scratch ABI " + archive.getName());
        if (!expected) return;
        for (var test : Map.of("MatchBuckets", "withExact", "IngredientUidIndex", "getOrCreateRow",
            TemporaryRecipeUidContract.ROLE.substring(TemporaryRecipeUidContract.ROLE.lastIndexOf('.') + 1),
            "addRecipe").entrySet()) {
            var type = read.apply("mezz.jei.library.recipes.collect." + test.getKey());
            var method = type.methods.stream().filter(m -> m.name.equals(test.getValue())).findFirst().orElseThrow();
            if (test.getValue().equals("addRecipe")) {
                var slot = (org.objectweb.asm.tree.VarInsnNode) java.util.Arrays.stream(method.instructions.toArray())
                    .filter(op -> op.getOpcode() == Opcodes.ALOAD).findFirst().orElseThrow();
                int original = slot.var;
                slot.var = 1;
                check(!TemporaryRecipeUidContract.supports(read), "changed supplier slot accepted");
                slot.var = original;
            }
            var mutation = new InsnNode(Opcodes.NOP);
            method.instructions.insert(mutation);
            check(!TemporaryRecipeUidContract.supports(read), "changed " + test.getKey() + " accepted");
            method.instructions.remove(mutation);
        }
    }

    private static void verifyRows() {
        var row = new TemporaryRecipeUids();
        var nativeRow = new Object2ObjectOpenHashMap<Object, Object>();
        var first = new String("first");
        Object[] keys = {first, first, new String("first"), new Object(), "Aa", "BB", null, null, first};
        for (var key : keys) {
            Object value = new Object();
            check(row.getOrDefault(key, first) == nativeRow.getOrDefault(key, first), "presence");
            check(row.put(key, value) == nativeRow.put(key, value), "old value");
            var a = new ArrayList<Object>();
            var b = new ArrayList<Object>();
            row.forEach((k, v) -> { a.add(k); a.add(v); });
            nativeRow.forEach((k, v) -> { b.add(k); b.add(v); });
            check(a.size() == b.size(), "row size");
            for (int i = 0; i < a.size(); ++i) check(a.get(i) == b.get(i), "key/value order");
        }
        var custom = new Key();
        var original = new Key();
        var other = new TemporaryRecipeUids();
        var before = new Object2ObjectOpenHashMap<Object, Object>();
        other.getOrDefault(custom, null);
        before.getOrDefault(original, null);
        other.put(custom, first);
        before.put(original, first);
        other.getOrDefault(custom, null);
        before.getOrDefault(original, null);
        check(custom.hashes == original.hashes && original.hashes > 0 && custom.checks == original.checks,
            "preserve custom hash and equals invocations");
        var cache = new TemporaryRecipeUids.BooleanBuckets();
        Object exact = new Object(), grouping = new Object(), both = new Object();
        cache.observe(exact, Boolean.TRUE, null);
        cache.observe(grouping, null, Boolean.TRUE);
        cache.observe(both, Boolean.TRUE, Boolean.TRUE);
        cache.observe(new Object(), Boolean.FALSE, null);
        check(cache.find(Boolean.TRUE, null) == exact && cache.find(null, Boolean.TRUE) == grouping
            && cache.find(Boolean.TRUE, Boolean.TRUE) == both && cache.find(null, null) == null
            && cache.find(Boolean.FALSE, null) == null && cache.find(new ArrayList<>(), Boolean.TRUE) == null,
            "cache only immutable presence buckets");
    }

    private static final class Key {
        int hashes, checks;
        @Override public int hashCode() { ++hashes; return 1; }
        @Override public boolean equals(Object other) { ++checks; return this == other; }
    }

    private static void check(boolean valid, String detail) {
        if (!valid) throw new AssertionError(detail);
    }
}

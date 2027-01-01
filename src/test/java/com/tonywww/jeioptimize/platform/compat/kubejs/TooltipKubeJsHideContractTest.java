package com.tonywww.jeioptimize.platform.compat.kubejs;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.io.IOException;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/** Pass KubeJS JARs containing the Forge 2001.6.5 or NeoForge 26.1.2 removal event. */
public final class TooltipKubeJsHideContractTest {
    public static void main(String[] args) throws IOException {
        verifyPatterns();
        if (args.length == 0 || KubeJsHideContract.matches(null) || KubeJsHideContract.matchesRemoveEntries(null)
            || KubeJsHideContract.matchesRegexLookup(null) || KubeJsHideContract.matchesRemoveRecipes(null)) {
            throw new AssertionError("A real KubeJS hide event is required");
        }
        for (String path : args) {
            ClassNode event = new ClassNode();
            boolean modern;
            try (var zip = new ZipFile(path)) {
                var entry = zip.getEntry("dev/latvian/mods/kubejs/integration/jei/JEIRemoveEntriesKubeEvent.class");
                modern = entry != null;
                if (!modern) {
                    entry = zip.getEntry("dev/latvian/mods/kubejs/integration/forge/jei/HideJEIEventJS.class");
                } else {
                    verifyRegexLookup(zip);
                    verifyRecipeRemoval(zip);
                }
                if (entry == null) {
                    throw new AssertionError("No supported event in " + path);
                }
                try (var in = zip.getInputStream(entry)) {
                    new ClassReader(in).accept(event, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                }
            }
            Predicate<ClassNode> matches = modern ? KubeJsHideContract::matchesRemoveEntries : KubeJsHideContract::matches;
            if (!matches.test(event) || KubeJsHideContract.matches(event) == KubeJsHideContract.matchesRemoveEntries(event)) {
                throw new AssertionError("Unsupported hide loop in " + path);
            }
            String name = modern ? "remove" : "hide";
            int predicateSlot = modern ? 3 : 2;
            var hide = event.methods.stream().filter(m -> m.name.equals(name)).findFirst().orElseThrow();
            for (var op : hide.instructions) {
                if (op instanceof VarInsnNode local && local.var == predicateSlot) {
                    local.var = 5;
                    if (matches.test(event)) {
                        throw new AssertionError("Accepted a different predicate slot");
                    }
                    local.var = predicateSlot;
                } else if (op instanceof JumpInsnNode branch && branch.getOpcode() == Opcodes.IFEQ) {
                    var destination = branch.label;
                    branch.label = null;
                    if (matches.test(event)) {
                        throw new AssertionError("Accepted an unknown loop exit");
                    }
                    branch.label = destination;
                }
            }
            if (!matches.test(event)) {
                throw new AssertionError("Did not recognize the restored class");
            }
        }
    }

    private static void verifyRecipeRemoval(ZipFile zip) throws IOException {
        ClassNode type = new ClassNode();
        try (var in = zip.getInputStream(zip.getEntry("dev/latvian/mods/kubejs/integration/jei/JEIRemoveRecipesKubeEvent.class"))) {
            new ClassReader(in).accept(type, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        if (!KubeJsHideContract.matchesRemoveRecipes(type)) {
            throw new AssertionError("Expected category lookup and recipe removal in " + zip.getName());
        }
        var after = type.methods.stream().filter(m -> m.name.equals("afterPosted")).findFirst().orElseThrow();
        for (var op : after.instructions) {
            if (op instanceof MethodInsnNode call && call.name.equals("getIdentifier")) {
                call.owner = "other/Provider";
                if (KubeJsHideContract.matchesRemoveRecipes(type)) {
                    throw new AssertionError("Accepted an unknown identifier provider");
                }
                return;
            }
        }
        throw new AssertionError("Missing recipe identifier lookup");
    }

    private static void verifyRegexLookup(ZipFile zip) throws IOException {
        ClassNode type = new ClassNode();
        try (var in = zip.getInputStream(zip.getEntry("dev/latvian/mods/kubejs/holder/RegExHolderSet.class"))) {
            new ClassReader(in).accept(type, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        if (!KubeJsHideContract.matchesRegexLookup(type)) {
            throw new AssertionError("Expected KubeJS identifier lookup in " + zip.getName());
        }
        for (var method : type.methods) {
            for (var op : method.instructions) {
                if (op instanceof MethodInsnNode call && call.name.equals("find")) {
                    call.name = "matches";
                    if (KubeJsHideContract.matchesRegexLookup(type)) {
                        throw new AssertionError("Changed regex predicate accepted");
                    }
                    return;
                }
            }
        }
        throw new AssertionError("Missing original find call");
    }

    private static void verifyPatterns() {
        for (String source : new String[] {"refinedstorage:red_.*", "mekmm:.*lathing.*", "storage:blue",
            "a:b.*b.*", "a:aba.*aba", "a:.*", "^a:tools/x$", "a:b_3-x.*"}) {
            Pattern original = Pattern.compile(source);
            ItemIdPattern filter = ItemIdPattern.parse(original);
            if (filter == null || filter.possible("unrelated", "red_controller")) {
                throw new AssertionError("Missing namespace prefilter " + source);
            }
            for (String id : new String[] {"refinedstorage:red_controller", "x_refinedstorage:red_controller",
                "refinedstorage:blue", "mekmm:horizontal_lathing", "a:abababa", "a:ababa", "a:b",
                "a:bb", "aa:tools/x", "a:tools/x", "a:b_3-x/a", "a:b_3", "a:", "other:a:bb", "a:b:bb"}) {
                int colon = id.indexOf(':');
                if (original.matcher(id).find() && !filter.possible(id.substring(0, colon), id.substring(colon + 1))) {
                    throw new AssertionError("Excluded a real match " + source + " on " + id);
                }
            }
        }
        if (ItemIdPattern.parse(Pattern.compile("a:foo.*")).possible("a", "barfoo")
            || ItemIdPattern.parse(Pattern.compile("a:.*lathe.*")).possible("a", "unrelated")) {
            throw new AssertionError("Missing literal path check");
        }
        for (String unsupported : new String[] {"a:b|x:y", "x:(a|b)", "a:b?", "a:[abc]", "a:b\\.",
            "a:b.c", "a:.*\\d", "a:foo(?=bar)", "a\\Q:b\\E", "(?i:a):.*", "a:" + "b".repeat(255)}) {
            if (ItemIdPattern.parse(Pattern.compile(unsupported)) != null) {
                throw new AssertionError("Unsafe prefilter " + unsupported);
            }
        }
        for (int flags : new int[] {Pattern.CASE_INSENSITIVE, Pattern.LITERAL, Pattern.COMMENTS, Pattern.DOTALL}) {
            if (ItemIdPattern.parse(Pattern.compile("a:foo.*", flags)) != null) {
                throw new AssertionError("Unexpected regex flags accepted");
            }
        }
    }
}

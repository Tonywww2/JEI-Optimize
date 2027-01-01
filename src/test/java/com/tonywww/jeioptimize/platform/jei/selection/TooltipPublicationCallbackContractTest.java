package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;

import java.io.IOException;
import java.util.List;
import java.util.function.Predicate;
import java.util.zip.ZipFile;

/** Pass any combination of actual Sendims, NuclearCraft, Forge universal and modern KubeJS jars. */
public final class TooltipPublicationCallbackContractTest {
    private record Case(String type, String method, Predicate<ClassNode> supported) { }

    public static void main(String[] args) throws IOException {
        var cases = List.of(
            new Case("com/tonywww/slashblade_sendims/compat/jei/JEICompat", "onRuntimeAvailable",
                PublicationCallbackContract::sendims),
            new Case("igentuman/nc/compat/jei/JEIPlugin", "isKnownIsotopeFluid",
                PublicationCallbackContract::nuclearCraft),
            new Case("net/minecraftforge/common/crafting/PartialNBTIngredient", "test",
                PublicationCallbackContract::partialNbt),
            new Case("dev/latvian/mods/kubejs/holder/RegExHolderSet", "contains",
                PublicationCallbackContract::regexHolderSet));
        if (args.length == 0 || cases.stream().anyMatch(c -> c.supported.test(null))) {
            throw new AssertionError("Expected at least one known callback class");
        }
        for (String path : args) {
            boolean found = false;
            try (ZipFile jar = new ZipFile(path)) {
                for (var contract : cases) {
                    var entry = jar.getEntry(contract.type + ".class");
                    if (entry == null) {
                        continue;
                    }
                    found = true;
                    var type = new ClassNode();
                    try (var in = jar.getInputStream(entry)) {
                        new ClassReader(in).accept(type, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                    }
                    if (!contract.supported.test(type)) {
                        throw new AssertionError("Unsupported callback " + contract.type);
                    }
                    type.methods.stream().filter(m -> m.name.equals(contract.method))
                        .forEach(m -> m.instructions.insert(new InsnNode(Opcodes.NOP)));
                    if (contract.supported.test(type)) {
                        throw new AssertionError("Unexpected code was accepted in " + contract.type);
                    }
                }
            }
            if (!found) {
                throw new AssertionError("No known callback in " + path);
            }
        }
    }
}

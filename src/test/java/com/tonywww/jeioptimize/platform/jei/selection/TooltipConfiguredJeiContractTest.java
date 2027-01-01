package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.io.IOException;
import java.util.zip.ZipFile;

/** Optional real-artifact regression: pass Configured 2.2.3 and JEI 15.74.0.228 JARs, in this order. */
public final class TooltipConfiguredJeiContractTest {
    public static void main(String[] args) throws IOException {
        ClassNode provider = read(args[0], "com/mrcrayfish/configured/impl/jei/JeiConfigProvider");
        ClassNode adapter = read(args[1], "mezz/jei/common/config/ConfigManagerAdapter$ConfigFile");
        check(provider, adapter, true, "known Configured and JEI");
        check(null, adapter, false, "no Configured");
        check(provider, null, false, "old JEI without adapter");

        var list = provider.methods.stream().filter(m -> m.name.equals("getConfigurationsForMod")).findFirst().orElseThrow();
        for (var op : list.instructions.toArray()) {
            if (op instanceof MethodInsnNode call && call.name.equals("flatMap")) {
                var duplicate = call.clone(null);
                list.instructions.insert(call, duplicate);
                check(provider, adapter, false, "ambiguous flatMap");
                list.instructions.remove(duplicate);
            } else if (op instanceof InvokeDynamicInsnNode site && site.bsmArgs[1] instanceof Handle handle) {
                site.bsmArgs[1] = new Handle(handle.getTag(), handle.getOwner(), "unexpected", handle.getDesc(), handle.isInterface());
                check(provider, adapter, false, "unrecognized provider method reference: " + handle.getName());
                site.bsmArgs[1] = handle;
            }
        }
        for (var method : adapter.methods) {
            for (var op : method.instructions) {
                if (method.name.equals("getPath") && op instanceof InvokeDynamicInsnNode site && site.bsmArgs[1] instanceof Handle handle) {
                    site.bsmArgs[1] = new Handle(handle.getTag(), handle.getOwner(), "anotherFailure", handle.getDesc(), handle.isInterface());
                    check(provider, adapter, false, "different missing-path exception supplier");
                    site.bsmArgs[1] = handle;
                } else if (method.name.equals("getPath") && op instanceof MethodInsnNode call && call.name.equals("orElseThrow")) {
                    call.name = "get";
                    check(provider, adapter, false, "different missing-path contract");
                    call.name = "orElseThrow";
                } else if (method.name.equals("lambda$getPath$0") && op instanceof LdcInsnNode message
                    && "Config schema is inactive: %s".equals(message.cst)) {
                    message.cst = "changed diagnostic";
                    check(provider, adapter, false, "unknown exception diagnostic");
                    message.cst = "Config schema is inactive: %s";
                }
            }
        }
        check(provider, adapter, true, "restored original bytecode");
        System.out.println("Configured/JEI real-archive selection and ABI drift checks passed.");
    }

    private static ClassNode read(String path, String name) throws IOException {
        try (var jar = new ZipFile(path); var in = jar.getInputStream(jar.getEntry(name + ".class"))) {
            var node = new ClassNode();
            new ClassReader(in).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    private static void check(ClassNode provider, ClassNode adapter, boolean expected, String reason) {
        if (IntegrationContracts.configuredJeiFiles(provider, adapter) != expected) {
            throw new AssertionError(reason);
        }
    }
}

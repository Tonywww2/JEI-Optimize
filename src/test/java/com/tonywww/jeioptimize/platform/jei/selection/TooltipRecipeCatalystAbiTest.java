package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.zip.ZipFile;

/** Checks callback descriptors against every overload selected by the compiled catalyst mixin. */
public final class TooltipRecipeCatalystAbiTest {
    private static final String TARGET = "mezz/jei/library/load/registration/RecipeCatalystRegistration.class";
    private static final String MIXIN =
        "com/tonywww/jeioptimize/platform/mixin/registration/RecipeCatalystRegistrationCountMixin.class";
    private static final String CALLBACK = "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfo;";

    private TooltipRecipeCatalystAbiTest() {
    }

    public static void verify() throws IOException {
        ClassNode mixin = readResource(MIXIN);
        ClassNode target = readResource(TARGET);
        verifyTargets(mixin, target, "compile classpath");
        // JEI 15.74 adds private helpers and a public Consumer overload with the same name.
        // A name-only selector also matches these methods, although its callback cannot accept them.
        target.methods.add(new MethodNode(Opcodes.ACC_PRIVATE, "addRecipeCatalyst", "(Ljava/lang/Object;)V", null, null));
        verifyTargets(mixin, target, "additional incompatible overload");
    }

    public static void verifyArchive(ZipFile archive) throws IOException {
        var entry = archive.getEntry(TARGET);
        if (entry == null) {
            return;
        }
        try (InputStream stream = archive.getInputStream(entry)) {
            verifyTargets(readResource(MIXIN), read(stream), archive.getName());
        }
        System.out.println("Recipe catalyst callback ABI verified: " + archive.getName());
    }

    private static void verifyTargets(ClassNode mixin, ClassNode target, String source) {
        int matched = 0;
        for (MethodNode handler : mixin.methods) {
            if (handler.visibleAnnotations == null) {
                continue;
            }
            for (AnnotationNode annotation : handler.visibleAnnotations) {
                if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;")) {
                    continue;
                }
                for (String selector : selectors(annotation)) {
                    int descriptorStart = selector.indexOf('(');
                    String name = descriptorStart < 0 ? selector : selector.substring(0, descriptorStart);
                    String descriptor = descriptorStart < 0 ? null : selector.substring(descriptorStart);
                    for (MethodNode method : target.methods) {
                        if (!method.name.equals(name) || (descriptor != null && !method.desc.equals(descriptor))) {
                            continue;
                        }
                        String expected = method.desc.substring(0, method.desc.indexOf(')')) + CALLBACK + ")V";
                        if (!handler.desc.equals(expected) && !handler.desc.equals("(" + CALLBACK + ")V")) {
                            throw new AssertionError("Incompatible catalyst callback " + handler.name
                                + handler.desc + " selects " + method.name + method.desc + " in " + source);
                        }
                        if ((handler.access & Opcodes.ACC_STATIC) != (method.access & Opcodes.ACC_STATIC)) {
                            throw new AssertionError("Catalyst callback static modifier differs in " + source);
                        }
                        matched++;
                    }
                }
            }
        }
        if (matched == 0) {
            throw new AssertionError("No catalyst registration callback matched in " + source);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> selectors(AnnotationNode inject) {
        for (int index = 0; index < inject.values.size(); index += 2) {
            if ("method".equals(inject.values.get(index))) {
                return (List<String>) inject.values.get(index + 1);
            }
        }
        throw new AssertionError("Catalyst callback has no target selector");
    }

    private static ClassNode readResource(String resource) throws IOException {
        try (InputStream stream = TooltipRecipeCatalystAbiTest.class.getResourceAsStream("/" + resource)) {
            if (stream == null) {
                throw new AssertionError("Missing class resource: " + resource);
            }
            return read(stream);
        }
    }

    private static ClassNode read(InputStream stream) throws IOException {
        ClassNode node = new ClassNode();
        new ClassReader(stream).accept(node, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return node;
    }
}

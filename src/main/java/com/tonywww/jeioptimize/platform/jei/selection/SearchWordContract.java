package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

/** This hook is local to the immutable regex transform. It never replaces JEI's set or trim policy. */
final class SearchWordContract {
    private SearchWordContract() {}

    static boolean supports(ClassNode info) {
        if (info == null) {
            return false;
        }
        for (var method : info.methods) {
            if ((method.access & Opcodes.ACC_STATIC) == 0 || !method.name.equals("addSplitStrings")
                || !method.desc.equals("(Ljava/util/Set;Ljava/lang/String;)V")) {
                continue;
            }
            int calls = 0;
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEVIRTUAL
                    && call.owner.equals("java/util/regex/Pattern") && call.name.equals("split")
                    && call.desc.equals("(Ljava/lang/CharSequence;)[Ljava/lang/String;")) {
                    calls++;
                }
            }
            return calls == 1;
        }
        return false;
    }
}

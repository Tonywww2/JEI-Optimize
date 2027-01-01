package com.tonywww.jeioptimize.platform.jei.selection;

import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState.Publication;
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState.Startup;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import static com.tonywww.jeioptimize.platform.jei.selection.MixinRequirements.PLUGIN_CALLBACK_DESCRIPTOR;

/** Pure bytecode checks. The loader can ask for the caller or any starter hook first. */
final class StartupMixinContracts {
    static final String STARTER = "mezz.jei.library.startup.JeiStarter";
    static final String CALLER = "mezz.jei.library.load.PluginCaller";
    private static final String SET_RUNTIME = "(Lmezz/jei/api/runtime/IJeiRuntime;)V";

    private StartupMixinContracts() {}

    static Startup inspect(ClassNode starter, ClassNode caller) {
        MethodNode start = method(starter, "start", "()V", false);
        boolean lifecycle = start != null && method(starter, "stop", "()V", false) != null;
        boolean routing = canRouteCallbacks(caller);
        return new Startup(lifecycle, routing, lifecycle && routing
            ? publication(starter, start) : Publication.UNSUPPORTED);
    }

    static boolean canRouteCallbacks(ClassNode caller) {
        // Only the argument is wrapped at HEAD. EMI can redirect uses of the Consumer.
        return method(caller, "callOnPlugins", PLUGIN_CALLBACK_DESCRIPTOR, true) != null;
    }

    static boolean hasDispatchIterator(ClassNode caller) {
        MethodNode dispatch = method(caller, "callOnPlugins", PLUGIN_CALLBACK_DESCRIPTOR, true);
        if (dispatch == null) {
            return false;
        }
        int stage = 0;
        for (var insn : dispatch.instructions) {
            if (!(insn instanceof MethodInsnNode call)) {
                continue;
            }
            if (call.owner.equals("java/util/List") && call.name.equals("iterator")) {
                if (stage != 0 || !call.desc.equals("()Ljava/util/Iterator;")) return false;
                stage++;
            } else if (call.owner.equals("java/util/Iterator") && call.name.equals("hasNext")) {
                if (stage != 1 || !call.desc.equals("()Z")) return false;
                stage++;
            } else if (call.owner.equals("java/util/Iterator") && call.name.equals("next")) {
                if (stage != 2 || !call.desc.equals("()Ljava/lang/Object;")) return false;
                stage++;
            } else if (call.owner.equals("java/util/function/Consumer") && call.name.equals("accept")) {
                if (stage != 3 || !call.desc.equals("(Ljava/lang/Object;)V")) return false;
                stage++;
            } else if (call.owner.equals("java/util/Iterator") || call.owner.equals("java/util/List")
                && !call.name.equals("size") && !call.name.equals("isEmpty")) {
                // A mutating dispatcher cannot be resumed on the unconsumed sublist.
                return false;
            }
        }
        return stage == 4;
    }

    private static MethodNode method(ClassNode node, String name, String descriptor, boolean isStatic) {
        if (node == null) {
            return null;
        }
        MethodNode found = null;
        for (MethodNode method : node.methods) {
            if (name.equals(method.name) && descriptor.equals(method.desc)) {
                if (found != null || (method.access & Opcodes.ACC_PUBLIC) == 0
                    || ((method.access & Opcodes.ACC_STATIC) != 0) != isStatic
                    || (method.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0
                    || method.instructions.size() == 0) {
                    return null;
                }
                found = method;
            }
        }
        return found;
    }

    private static Publication publication(ClassNode starter, MethodNode start) {
        boolean modern = false;
        for (var field : starter.fields) {
            if ("running".equals(field.name)) {
                if (modern || !"Z".equals(field.desc) || (field.access & (Opcodes.ACC_STATIC | Opcodes.ACC_FINAL)) != 0) {
                    return Publication.UNSUPPORTED;
                }
                modern = true;
            }
        }

        boolean sending = false;
        boolean delivered = false;
        boolean installed = false;
        boolean running = false;
        int previousOpcode = -1;
        for (AbstractInsnNode insn : start.instructions) {
            if (insn instanceof LdcInsnNode constant && "Sending Runtime".equals(constant.cst)) {
                if (sending) {
                    return Publication.UNSUPPORTED;
                }
                sending = true;
            } else if (insn instanceof MethodInsnNode call) {
                if ("mezz/jei/library/load/PluginCaller".equals(call.owner) && "callOnPlugins".equals(call.name)) {
                    if (delivered || call.getOpcode() != Opcodes.INVOKESTATIC || !PLUGIN_CALLBACK_DESCRIPTOR.equals(call.desc)) {
                        return Publication.UNSUPPORTED;
                    }
                    delivered = sending;
                } else if ("mezz/jei/common/Internal".equals(call.owner) && "setRuntime".equals(call.name)) {
                    if (!delivered || installed || call.getOpcode() != Opcodes.INVOKESTATIC || !SET_RUNTIME.equals(call.desc)) {
                        return Publication.UNSUPPORTED;
                    }
                    installed = true;
                }
            } else if (insn instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTFIELD
                && field.owner.equals(starter.name) && ("running".equals(field.name) || installed && "Z".equals(field.desc))) {
                // A renamed flag after setRuntime must not be mistaken for a legacy starter.
                if (!modern || !installed || running || !"running".equals(field.name)
                    || !"Z".equals(field.desc) || previousOpcode != Opcodes.ICONST_1) {
                    return Publication.UNSUPPORTED;
                }
                running = true;
            }
            if (insn.getOpcode() >= 0) {
                previousOpcode = insn.getOpcode();
            }
        }
        if (!installed || modern != running) {
            return Publication.UNSUPPORTED;
        }
        return modern ? Publication.MODERN : Publication.LEGACY;
    }

    /** require=0 can silently lose a redirect to a competing Mixin. Inspect the actual invocations. */
    static boolean hasAppliedHooks(ClassNode starter, Publication publication) {
        MethodNode start = method(starter, "start", "()V", false);
        MethodNode stop = method(starter, "stop", "()V", false);
        if (start == null || stop == null || !calls(starter, stop, "jeiOptimize$cancelJeiStartup")) {
            return false;
        }
        if (publication == Publication.UNSUPPORTED) {
            return false;
        }
        boolean head = false;
        boolean sending = false;
        boolean callbacks = false;
        boolean installed = false;
        boolean running = false;
        for (AbstractInsnNode insn : start.instructions) {
            if (insn instanceof LdcInsnNode constant && "Sending Runtime".equals(constant.cst)) {
                sending = true;
            } else if (insn instanceof MethodInsnNode call && starter.name.equals(call.owner)) {
                if (call.name.endsWith("jeiOptimize$startJeiOnBackgroundThread")) {
                    head = true;
                } else if (call.name.endsWith("jeiOptimize$runRuntimeCallbacksOnMainThread")) {
                    callbacks = head && sending;
                } else if (call.name.endsWith(publication == Publication.MODERN
                    ? "jeiOptimize$captureRuntime" : "jeiOptimize$publishRuntimeOnMainThread")) {
                    installed = callbacks;
                } else if (call.name.endsWith("jeiOptimize$publishRuntimeAndMarkRunning")) {
                    running = installed;
                }
            }
        }
        return installed && running == (publication == Publication.MODERN);
    }

    private static boolean calls(ClassNode target, MethodNode method, String handler) {
        for (AbstractInsnNode insn : method.instructions) {
            if (insn instanceof MethodInsnNode call && target.name.equals(call.owner) && call.name.endsWith(handler)) {
                return true;
            }
        }
        return false;
    }
}

package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.HashMap;
import java.util.Map;

import static com.tonywww.jeioptimize.platform.jei.selection.MixinRequirements.PLUGIN_CALLBACK_DESCRIPTOR;

/** Only JEI's own simple forwarding lambdas, never a title supplied by a different caller. */
final class PluginStageContract {
    static final String LOADER = "mezz.jei.library.load.PluginLoader";
    static final String API = "mezz.jei.api.IModPlugin";
    private static final String FEATURES = "mezz/jei/library/startup/PluginAwareJeiFeatures";

    private PluginStageContract() {}

    static Map<String, String> emptyStages(ClassNode api, ClassNode loader, ClassNode starter) {
        var result = new HashMap<String, String>();
        inspect(result, api, starter, "start", "Configuring JEI", "configureJei");
        inspect(result, api, loader, "registerSubtypes", "Registering item subtypes", "registerItemSubtypes");
        inspect(result, api, loader, "registerSubtypes", "Registering fluid subtypes", "registerFluidSubtypes");
        return Map.copyOf(result);
    }

    private static void inspect(Map<String, String> stages, ClassNode api, ClassNode host, String method,
                                String title, String callback) {
        if (api == null || !API.replace('.', '/').equals(api.name)) return;
        MethodNode found = null;
        for (var m : api.methods) {
            if (!m.name.equals(callback)) continue;
            if (found != null || (m.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT)) != 0) return;
            int ops = 0;
            for (var i : m.instructions) {
                if (i.getOpcode() < 0) continue;
                if (i.getOpcode() != Opcodes.RETURN) return;
                ops++;
            }
            if (ops != 1) return;
            found = m;
        }
        if (found != null && forwarder(host, method, title, callback, found.desc)) stages.put(title, callback);
    }

    static boolean categories(ClassNode loader, ClassNode caller) {
        return StartupMixinContracts.hasDispatchIterator(caller)
            && forwarder(loader, "createRecipeCategories", "Registering categories", "registerCategories",
                "(Lmezz/jei/api/registration/IRecipeCategoryRegistration;)V");
    }

    private static boolean forwarder(ClassNode host, String method, String title, String callback, String desc) {
        if (host == null) return false;
        Handle target = null;
        for (var m : host.methods) {
            if (!m.name.equals(method)) continue;
            boolean label = false;
            Handle lambda = null;
            for (var insn : m.instructions) {
                if (insn instanceof LdcInsnNode constant && title.equals(constant.cst)) {
                    label = true;
                } else if (label && insn instanceof InvokeDynamicInsnNode dyn) {
                    if (lambda != null || !dyn.name.equals("accept") || !dyn.bsm.getOwner().equals("java/lang/invoke/LambdaMetafactory")
                        || dyn.bsmArgs.length < 2 || !(dyn.bsmArgs[1] instanceof Handle handle)
                        || !host.name.equals(handle.getOwner()) || handle.getTag() != Opcodes.H_INVOKESTATIC) return false;
                    lambda = handle;
                } else if (label && insn instanceof MethodInsnNode call && call.name.equals("callOnPlugins")) {
                    if (lambda == null || target != null || !PLUGIN_CALLBACK_DESCRIPTOR.equals(call.desc)
                        || !call.owner.equals("mezz/jei/library/load/PluginCaller")) return false;
                    target = lambda;
                    label = false;
                }
            }
        }
        if (target == null) return false;
        for (var m : host.methods) {
            if (!m.name.equals(target.getName()) || !m.desc.equals(target.getDesc())) continue;
            boolean seen = false;
            boolean config = callback.equals("configureJei");
            for (var insn : m.instructions) {
                int op = insn.getOpcode();
                if (op < 0 || op == Opcodes.ALOAD) continue;
                if (op == Opcodes.RETURN) return seen;
                if (insn instanceof MethodInsnNode call) {
                    if (!seen && op == Opcodes.INVOKEINTERFACE && call.owner.equals("mezz/jei/api/IModPlugin")
                        && call.name.equals(callback) && call.desc.equals(desc)) {
                        seen = true;
                        continue;
                    }
                    if (config && (call.owner.equals(FEATURES) && call.name.equals("<init>")
                        || call.owner.equals("mezz/jei/common/Internal") && call.name.equals("getJeiFeatures"))) continue;
                }
                if (config && (op == Opcodes.DUP || insn instanceof TypeInsnNode type && op == Opcodes.NEW
                    && FEATURES.equals(type.desc))) continue;
                return false;
            }
        }
        return false;
    }
}

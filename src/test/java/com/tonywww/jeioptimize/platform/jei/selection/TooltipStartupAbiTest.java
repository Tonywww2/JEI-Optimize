package com.tonywww.jeioptimize.platform.jei.selection;

import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;

import static com.tonywww.jeioptimize.platform.jei.selection.MixinRequirements.*;

/** Exercise the real selector in both orders, without loading JEI or applying Mixins. */
final class TooltipStartupAbiTest {
    private static final String STARTER = "mezz.jei.library.startup.JeiStarter";
    private static final String CALLER = "mezz.jei.library.load.PluginCaller";

    static void verify() throws IOException {
        ClassNode starter = read(STARTER);
        ClassNode caller = read(CALLER);
        verifyArchive(starter, caller, "compile classpath");
        reject(starter, null, "missing plugin caller");
        reject(null, caller, "missing starter");
        MethodNode start = method(starter, "start");
        MethodNode stop = method(starter, "stop");
        stop.desc = "(I)V";
        reject(starter, caller, "changed stop descriptor");
        stop.desc = "()V";
        start.access |= Opcodes.ACC_STATIC;
        reject(starter, caller, "static start");
        start.access &= ~Opcodes.ACC_STATIC;

        boolean sending = false;
        for (var insn : start.instructions.toArray()) {
            if (insn instanceof LdcInsnNode title && "Sending Runtime".equals(title.cst)) {
                title.cst = "Sending Changed Runtime";
                reject(starter, caller, "changed runtime title");
                title.cst = "Sending Runtime";
                sending = true;
            } else if (sending && insn instanceof MethodInsnNode call && call.name.equals("callOnPlugins")) {
                call.name = "changed";
                reject(starter, caller, "sending callback absent");
                call.name = "callOnPlugins";
            } else if (insn instanceof MethodInsnNode call && call.name.equals("setRuntime")) {
                call.name = "installRuntime";
                select(starter, caller, false, false);
                call.name = "setRuntime";
                var duplicate = new MethodInsnNode(call.getOpcode(), call.owner, call.name, call.desc, false);
                start.instructions.insert(call, duplicate);
                reject(starter, caller, "duplicate runtime installation");
                start.instructions.remove(duplicate);
            } else if (insn instanceof FieldInsnNode field && field.name.equals("running")
                && field.getOpcode() == Opcodes.PUTFIELD) {
                field.name = "started";
                reject(starter, caller, "missing running write");
                var flag = starter.fields.stream().filter(f -> "running".equals(f.name)).findFirst().orElseThrow();
                flag.name = "started";
                reject(starter, caller, "renamed flag is not a legacy layout");
                flag.name = field.name = "running";
                var wrongValue = new InsnNode(Opcodes.ICONST_0);
                start.instructions.insertBefore(field, wrongValue);
                reject(starter, caller, "running must be true");
                start.instructions.remove(wrongValue);
            }
        }
        verifyArchive(starter, caller, "restored");
    }

    private static void reject(ClassNode starter, ClassNode caller, String reason) {
        var contract = StartupMixinContracts.inspect(starter, caller);
        if (contract.supported() || contract.publication() != JeiOptCompatibilityState.Publication.UNSUPPORTED) {
            throw new AssertionError("Unsafe asynchronous ABI accepted: " + reason);
        }
    }

    static void verifyArchive(ClassNode starter, ClassNode caller, String argument) {
        if (starter == null) {
            throw new AssertionError("Missing JeiStarter in " + argument);
        }
        boolean modern = starter.fields.stream().anyMatch(field -> field.name.equals("running"));
        select(starter, caller, true, modern);
    }

    private static void select(ClassNode starter, ClassNode caller, boolean supported, boolean modern) {
        for (boolean callerFirst : new boolean[] {false, true}) {
            var plugin = new JeiOptMixinPlugin();
            var targets = TooltipAbiTest.targetCache(plugin);
            targets.put(STARTER, starter);
            // The lifecycle is independent of optional search text classes on the startup classpath.
            targets.put("mezz.jei.gui.search.ElementPrefixParser", null);
            targets.put("mezz.jei.gui.ingredients.ListElementInfo", null);
            targets.put(PluginStageContract.API, null);
            targets.put(PluginStageContract.LOADER, null);
            targets.put(CALLER, caller);
            if (callerFirst) {
                plugin.shouldApplyMixin(CALLER, PLUGIN_CALLER_MIXIN);
            }
            boolean start = plugin.shouldApplyMixin(STARTER, STARTER_MIXIN);
            boolean callbacks = plugin.shouldApplyMixin(STARTER, STARTER_RUNTIME_CALLBACKS_MIXIN);
            boolean legacyHook = plugin.shouldApplyMixin(STARTER, STARTER_PUBLISH_LEGACY_MIXIN);
            boolean modernHook = plugin.shouldApplyMixin(STARTER, STARTER_PUBLISH_MODERN_MIXIN);
            boolean route = plugin.shouldApplyMixin(CALLER, PLUGIN_CALLER_MIXIN);
            if (JeiOptCompatibilityState.isAsyncStartupSupported() != supported
                || (supported && !(start && route)) || callbacks != supported
                || legacyHook != (supported && !modern) || modernHook != (supported && modern)) {
                throw new AssertionError("Incomplete startup group: supported=" + supported + ", modern=" + modern
                    + ", callerFirst=" + callerFirst + ", callbacks=" + callbacks + ", hooks=" + legacyHook + "/" + modernHook);
            }
        }
    }

    private static ClassNode read(String name) throws IOException {
        try (var input = TooltipStartupAbiTest.class.getResourceAsStream("/" + name.replace('.', '/') + ".class")) {
            ClassNode node = new ClassNode();
            new ClassReader(input).accept(node, 0);
            return node;
        }
    }

    private static MethodNode method(ClassNode node, String name) {
        return node.methods.stream().filter(m -> m.name.equals(name) && m.desc.equals("()V")).findFirst().orElseThrow();
    }
}

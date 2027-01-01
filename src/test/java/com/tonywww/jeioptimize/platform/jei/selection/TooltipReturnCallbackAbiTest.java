package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/** Guards RETURN injections against argument-slot reuse in optimized JEI jars. */
public final class TooltipReturnCallbackAbiTest {
    private static final String PACKAGE = "com/tonywww/jeioptimize/platform/mixin/";
    private static final List<String> CAN_ENCHANT_TARGETS = List.of(
        "mezz/jei/library/plugins/vanilla/anvil/AnvilRecipeMaker$EnchantmentData",
        "mezz/jei/library/plugins/vanilla/grindstone/GrindstoneRecipeMaker"
    );
    // JEI handlers that still read target arguments after HEAD. Each needs an ABI gate or a check in
    // verifyStableArguments; new readers should capture their arguments at HEAD instead.
    private static final Set<String> REVIEWED_ARGUMENT_READERS = Set.of(
        "AnvilEnchantmentRepresentativeMixin#jeiOptimize$limitCompatibleItems",
        "GrindstoneDisenchantModernMixin#jeiOptimize$limitDisenchantmentItems",
        "ExtendableRecipeCategoryHelperMixin#jeiOptimize$useComposedShulkerRecipeExtension",
        // OverlapContract.supportsNames verifies argument slots, both local sets and the iterator tail.
        "OverlappedTextMixin$ParserNames#jeiopt$names",
        "OverlappedTextMixin$ParserNames#jeiopt$namesWithAliases",
        "OverlappedTextMixin$InfoNames#jeiopt$names",
        // TemporaryRecipeUidContract.scratch pins slots 0..4 through the sole List.iterator call.
        "TemporaryRecipeUidsMixin$Role#jet$markScratch",
        // TemporaryRecipeUidContract.immutable pins the full record constructor, including its argument loads.
        "TemporaryRecipeUidsMixin$Bucket#jet$record",
        "IngredientFilterMixin#jeiopt$batchAddAfterConstruction",
        "ForgeMenuBatchMixin$Anvil#jeiOptimize$setInputQuietly",
        "ForgeMenuBatchMixin$Grindstone#jeiOptimize$setInputQuietly"
    );

    private TooltipReturnCallbackAbiTest() {
    }

    public static void verify() throws IOException {
        String[][] callbackOnly = {
            {"RecipeAddTimingMixin", "jeiopt$addRecipesEnd", "recipeTimer"},
            {"FuelRecipeMakerMixin", "jeiOptimize$compactFuelRecipes", "fuelManager"},
            {"ForgeMenuBatchMixin$Anvil", "jeiOptimize$computeFinalResult"},
            {"AnvilRecipeMakerTimingMixin", "jeiopt$anvilEnd"},
            {"AnvilRepresentativeContextMixin", "jeiOptimize$endRepresentativeSelection"},
            {"AnvilRecipeControlMixin", "jeiOptimize$limitRepairRecipes"},
            {"GrindstoneRepresentativeMixin", "jeiOptimize$limitRepairExamples"},
            {"GrindstoneRepresentativeMixin", "jeiOptimize$endRepresentativeSelection"},
            {"ListElementInfoTooltipCaptureMixin", "jeiopt$captureTooltip"}
        };
        for (String[] callback : callbackOnly) {
            ClassNode mixin = readResource(PACKAGE + callback[0]);
            MethodNode method = mixin.methods.stream().filter(candidate -> candidate.name.equals(callback[1]))
                .findFirst().orElseThrow();
            Type[] arguments = Type.getArgumentTypes(method.desc);
            boolean shared = callback.length == 3;
            check(arguments.length == (shared ? 2 : 1) && arguments[0].getClassName().startsWith(
                "org.spongepowered.asm.mixin.injection.callback.CallbackInfo"),
                callback[0] + ": RETURN must not read reused target argument slots");
            if (shared) {
                check(mixin.fields.stream().noneMatch(field -> field.desc.equals("Ljava/lang/ThreadLocal;")),
                    callback[0] + ": exceptional return must not retain the invocation on its thread");
                check(hasSharedRef(method, callback[2]), callback[0] + ": missing invocation-local RETURN state");
                check(mixin.methods.stream().anyMatch(candidate -> {
                    var inject = annotation(candidate, "Lorg/spongepowered/asm/mixin/injection/Inject;");
                    return inject != null && onlyAtHead(inject) && hasSharedRef(candidate, callback[2]);
                }), callback[0] + ": missing matching invocation-local HEAD state");
            }
        }
        for (String name : List.of("AnvilEnchantmentRepresentativeMixin", "GrindstoneDisenchantModernMixin")) {
            ClassNode mixin = readResource(PACKAGE + name);
            boolean guarded = false;
            for (MethodNode method : mixin.methods) {
                if (method.visibleAnnotations == null) { continue; }
                for (AnnotationNode inject : method.visibleAnnotations) {
                    if (!inject.desc.endsWith("/Inject;")) { continue; }
                    for (Object value : (List<?>) value(inject, "at")) {
                        AnnotationNode at = (AnnotationNode) value;
                        check("RETURN".equals(value(at, "value")) && Integer.valueOf(0).equals(value(at, "ordinal")),
                            name + ": only the normal result may read target arguments");
                        guarded = true;
                    }
                }
            }
            check(guarded, name + ": success-return callback exists");
        }
        for (String target : CAN_ENCHANT_TARGETS) {
            try (InputStream source = TooltipReturnCallbackAbiTest.class.getResourceAsStream("/" + target + ".class")) {
                if (source != null) { verifyCanEnchant(read(source), "compile classpath"); }
            }
        }
        verifyJeiArgumentReaders();
    }

    public static void verifyArchive(ZipFile archive) throws IOException {
        for (String target : CAN_ENCHANT_TARGETS) {
            var entry = archive.getEntry(target + ".class");
            if (entry == null) { continue; }
            try (InputStream source = archive.getInputStream(entry)) {
                verifyCanEnchant(read(source), archive.getName());
            }
        }
        verifyStableArguments(archive, "mezz/jei/library/recipes/ExtendableRecipeCategoryHelper",
            "getOptionalRecipeExtension", TooltipReturnCallbackAbiTest::isReturn);
        verifyStableArguments(archive, "mezz/jei/library/plugins/vanilla/anvil/AnvilHelper",
            "setAnvilMenu", TooltipReturnCallbackAbiTest::isSlotSet);
        verifyStableArguments(archive, "mezz/jei/forge/platform/RecipeHelper",
            "getGrindstoneResult", TooltipReturnCallbackAbiTest::isSlotSet);
        verifyStableArguments(archive, "mezz/jei/neoforge/platform/RecipeHelper",
            "getGrindstoneResult", TooltipReturnCallbackAbiTest::isSlotSet);
    }

    private static void verifyJeiArgumentReaders() throws IOException {
        String config;
        try (InputStream source = TooltipReturnCallbackAbiTest.class.getResourceAsStream("/justenoughthreads.mixins.json")) {
            check(source != null, "Missing processed Mixin config");
            config = new String(source.readAllBytes(), StandardCharsets.UTF_8);
        }
        Matcher entry = Pattern.compile("\"([A-Za-z0-9_.]+Mixin(?:\\$[A-Za-z0-9_]+)?)\"").matcher(config);
        int inspected = 0;
        while (entry.find()) {
            String name = entry.group(1);
            ClassNode mixin;
            try (InputStream source = TooltipReturnCallbackAbiTest.class.getResourceAsStream(
                "/" + PACKAGE + name.replace('.', '/') + ".class")) {
                if (source == null) { continue; }
                mixin = read(source);
            }
            if (!targetsJei(mixin)) { continue; }
            inspected++;
            for (MethodNode method : mixin.methods) {
                String key = name + "#" + method.name;
                check(!readsArgumentsAfterHead(method) || REVIEWED_ARGUMENT_READERS.contains(key),
                    key + " reads target arguments after HEAD; capture them at HEAD or add a reviewed bytecode check");
            }
        }
        check(inspected > 0, "No JEI Mixins were inspected");
    }

    private static boolean targetsJei(ClassNode mixin) {
        for (List<AnnotationNode> annotations : Arrays.asList(mixin.visibleAnnotations, mixin.invisibleAnnotations)) {
            if (annotations == null) { continue; }
            for (AnnotationNode annotation : annotations) {
                if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) { continue; }
                if (value(annotation, "targets") instanceof List<?> targets) {
                    for (Object target : targets) {
                        if (String.valueOf(target).replace('/', '.').startsWith("mezz.jei.")) { return true; }
                    }
                }
                if (value(annotation, "value") instanceof List<?> types) {
                    for (Object type : types) {
                        if (type instanceof Type target && target.getClassName().startsWith("mezz.jei.")) { return true; }
                    }
                }
            }
        }
        return false;
    }

    private static boolean hasSharedRef(MethodNode method, String name) {
        Type[] arguments = Type.getArgumentTypes(method.desc);
        int last = arguments.length - 1;
        if (last < 0 || !arguments[last].getDescriptor().equals("Lcom/llamalad7/mixinextras/sugar/ref/LocalRef;")) {
            return false;
        }
        List<AnnotationNode> annotations = new ArrayList<>();
        addParameterAnnotations(annotations, method.visibleParameterAnnotations, last);
        addParameterAnnotations(annotations, method.invisibleParameterAnnotations, last);
        return annotations.stream().anyMatch(a -> a.desc.equals("Lcom/llamalad7/mixinextras/sugar/Share;")
            && name.equals(value(a, "value")));
    }

    private static boolean readsArgumentsAfterHead(MethodNode method) {
        AnnotationNode inject = annotation(method, "Lorg/spongepowered/asm/mixin/injection/Inject;");
        boolean afterHead = inject != null && !onlyAtHead(inject);
        Type[] arguments = Type.getArgumentTypes(method.desc);
        for (int index = 0; index < arguments.length; index++) {
            List<AnnotationNode> parameter = new ArrayList<>();
            addParameterAnnotations(parameter, method.visibleParameterAnnotations, index);
            addParameterAnnotations(parameter, method.invisibleParameterAnnotations, index);
            for (AnnotationNode annotation : parameter) {
                if (annotation.desc.equals("Lcom/llamalad7/mixinextras/sugar/Local;")
                    && Boolean.TRUE.equals(value(annotation, "argsOnly"))) {
                    return true;
                }
            }
            boolean callback = arguments[index].getClassName()
                .startsWith("org.spongepowered.asm.mixin.injection.callback.CallbackInfo");
            boolean sugar = parameter.stream().anyMatch(annotation -> annotation.desc.startsWith("Lcom/llamalad7/mixinextras/sugar/"));
            if (afterHead && !callback && !sugar) { return true; }
        }
        return false;
    }

    private static void addParameterAnnotations(List<AnnotationNode> target, List<AnnotationNode>[] source, int index) {
        if (source != null && index < source.length && source[index] != null) { target.addAll(source[index]); }
    }

    private static AnnotationNode annotation(MethodNode method, String desc) {
        for (List<AnnotationNode> annotations : Arrays.asList(method.visibleAnnotations, method.invisibleAnnotations)) {
            if (annotations == null) { continue; }
            for (AnnotationNode annotation : annotations) {
                if (annotation.desc.equals(desc)) { return annotation; }
            }
        }
        return null;
    }

    private static boolean onlyAtHead(AnnotationNode inject) {
        if (!(value(inject, "at") instanceof List<?> points) || points.isEmpty()) { return false; }
        for (Object point : points) {
            if (!(point instanceof AnnotationNode at) || !"HEAD".equals(value(at, "value"))) { return false; }
        }
        return true;
    }

    private static void verifyStableArguments(ZipFile archive, String owner, String name,
        Predicate<AbstractInsnNode> injectionPoint) throws IOException {
        var entry = archive.getEntry(owner + ".class");
        if (entry == null) { return; }
        ClassNode target;
        try (InputStream source = archive.getInputStream(entry)) { target = read(source); }
        for (MethodNode method : target.methods) {
            if (!method.name.equals(name)) { continue; }
            AbstractInsnNode last = null;
            for (AbstractInsnNode instruction : method.instructions) {
                if (injectionPoint.test(instruction)) { last = instruction; }
            }
            if (last == null) { continue; }
            int slots = argumentSlots(method);
            for (AbstractInsnNode instruction = method.instructions.getFirst(); instruction != last;
                 instruction = instruction.getNext()) {
                int opcode = instruction.getOpcode();
                if (instruction instanceof VarInsnNode variable && opcode >= Opcodes.ISTORE
                    && opcode <= Opcodes.ASTORE && variable.var < slots) {
                    throw new AssertionError(owner + "." + name + " overwrites argument slot " + variable.var
                        + " before a Mixin reads it in " + archive.getName());
                }
            }
        }
    }

    private static boolean isReturn(AbstractInsnNode instruction) {
        return instruction.getOpcode() >= Opcodes.IRETURN && instruction.getOpcode() <= Opcodes.RETURN;
    }

    private static boolean isSlotSet(AbstractInsnNode instruction) {
        return instruction instanceof MethodInsnNode call
            && call.owner.equals("net/minecraft/world/inventory/Slot")
            && (call.name.equals("set") || call.name.equals("m_5852_"))
            && call.desc.equals("(Lnet/minecraft/world/item/ItemStack;)V");
    }

    private static int argumentSlots(MethodNode method) {
        int slots = (method.access & Opcodes.ACC_STATIC) == 0 ? 1 : 0;
        for (Type argument : Type.getArgumentTypes(method.desc)) { slots += argument.getSize(); }
        return slots;
    }

    private static void verifyCanEnchant(ClassNode target, String source) {
        for (MethodNode method : target.methods) {
            if (!method.name.equals("canEnchant")) { continue; }
            int argumentSlots = (method.access & Opcodes.ACC_STATIC) == 0 ? 1 : 0;
            for (Type argument : Type.getArgumentTypes(method.desc)) { argumentSlots += argument.getSize(); }
            int returns = 0;
            for (var instruction : method.instructions) {
                int opcode = instruction.getOpcode();
                if (returns == 0 && instruction instanceof VarInsnNode variable
                    && opcode >= Opcodes.ISTORE && opcode <= Opcodes.ASTORE && variable.var < argumentSlots) {
                    throw new AssertionError("Arguments change before normal canEnchant return in " + source);
                }
                if (opcode != Opcodes.IRETURN) { continue; }
                if (returns++ > 0) {
                    var previous = instruction.getPrevious();
                    while (previous != null && previous.getOpcode() < 0) { previous = previous.getPrevious(); }
                    check(previous != null && previous.getOpcode() == Opcodes.ICONST_0,
                        "Every later canEnchant return must be false in " + source);
                }
            }
            check(returns > 0, "canEnchant must have a normal return in " + source);
        }
    }

    private static Object value(AnnotationNode annotation, String key) {
        for (int index = 0; index < annotation.values.size(); index += 2) {
            if (key.equals(annotation.values.get(index))) { return annotation.values.get(index + 1); }
        }
        return null;
    }

    private static ClassNode readResource(String name) throws IOException {
        try (InputStream source = TooltipReturnCallbackAbiTest.class.getResourceAsStream("/" + name + ".class")) {
            check(source != null, "Missing class: " + name);
            return read(source);
        }
    }

    private static ClassNode read(InputStream stream) throws IOException {
        ClassNode node = new ClassNode();
        new ClassReader(stream).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return node;
    }

    private static void check(boolean condition, String message) {
        if (!condition) { throw new AssertionError(message); }
    }
}

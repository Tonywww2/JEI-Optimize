package com.tonywww.jeioptimize;

import com.google.gson.JsonParser;
import com.tonywww.jeioptimize.platform.jei.selection.JeiOptMixinPlugin;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Strict FI. Use the same rules on raw sources, class files and processed client bindings. */
public final class TooltipArchitectureTest {
    private static final String ROOT = "com/tonywww/jeioptimize/";
    static final String CLIENT_API = "<client-api>";
    private record Module(String name, int level, boolean closed) {}
    private final Map<String, Module> rules = new HashMap<>();
    private final Set<String> clientTrees = new HashSet<>();
    private final Map<String, Set<String>> classes = new TreeMap<>();
    private final Set<String> mixins = new HashSet<>();
    private final Set<String> checkedTypes = new HashSet<>();

    public static void main(String[] arguments) throws Exception {
        var test = new TooltipArchitectureTest();
        test.readLayers(resource("architecture/layers.txt"));
        var sources = new TooltipArchitectureSourcesTest(resource("architecture/version-patterns.txt").lines().toList());
        var raw = sources.graph(Path.of(System.getProperty("jet.architecture.root")));
        test.checkEdges("source", raw);

        var location = JeiOptMixinPlugin.class.getProtectionDomain().getCodeSource().getLocation();
        Path base = Path.of(location.toURI()).resolve(ROOT);
        try (var files = Files.walk(base)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                test.scan(new ClassReader(Files.readAllBytes(file)), sources);
            }
        }
        test.checkEdges("compiled", test.classes);
        int listed = test.checkManifest();
        System.out.println("FI architecture passed: R1-R5, layout, class/package/module cycles, client mixins="
            + listed);
    }

    private static String resource(String path) throws IOException {
        try (var input = TooltipArchitectureTest.class.getResourceAsStream("/" + path)) {
            if (input == null) {
                throw new AssertionError("Missing " + path);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private int checkManifest() throws IOException {
        var manifest = JsonParser.parseString(resource("justenoughthreads.mixins.json")).getAsJsonObject();
        String pkg = manifest.get("package").getAsString();
        if (!pkg.equals(ROOT.replace('/', '.') + "platform.mixin")
            || !manifest.get("plugin").getAsString().equals(JeiOptMixinPlugin.class.getName())
            || manifest.getAsJsonArray("mixins").size() != 0
            || (manifest.has("server") && manifest.getAsJsonArray("server").size() != 0)) {
            throw new AssertionError("R3 JEI hooks must use the physical client list and the external selector");
        }
        Set<String> listed = new HashSet<>();
        for (var entry : manifest.getAsJsonArray("client")) {
            String name = (pkg + "." + entry.getAsString()).replace('.', '/');
            if (!listed.add(name) || !mixins.contains(name) || !client(packageName(outer(name)))) {
                throw new AssertionError("Missing, duplicate or non-client Mixin " + name);
            }
        }
        if (listed.isEmpty()) {
            throw new AssertionError("No JEI client mixins");
        }
        return listed.size();
    }

    private void readLayers(String text) {
        Set<String> modules = new HashSet<>();
        int level = -1;
        boolean closed = false;
        for (String raw : text.lines().toList()) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\\s+");
            if ("client-only".equals(parts[0])) {
                if (parts.length != 2 || !parts[1].endsWith("..")
                    || !clientTrees.add(parts[1].substring(0, parts[1].length() - 2))) {
                    throw new AssertionError("Invalid client-only tree " + line);
                }
                continue;
            }
            if ("layer".equals(parts[0])) {
                if (parts.length < 4 || !Set.of("open", "closed").contains(parts[2])) {
                    throw new AssertionError("Invalid FI layer " + line);
                }
                level++;
                closed = "closed".equals(parts[2]);
                continue;
            }
            if (level < 0 || parts.length < 2 || !modules.add(parts[0])) {
                throw new AssertionError("Invalid FI module " + line);
            }
            Module module = new Module(parts[0], level, closed);
            for (int i = 1; i < parts.length; i++) {
                if (rules.put(parts[i], module) != null) {
                    throw new AssertionError("Duplicate FI mapping for " + parts[i]);
                }
            }
        }
        if (module("JeiOptimize").level != level || module("platform.ModEntrypoint").level != level) {
            throw new AssertionError("R2 entry wiring must be in the outermost layer");
        }
    }

    private Module module(String name) {
        Module exact = rules.get(name);
        if (exact != null) {
            return exact;
        }
        Module owner = rules.get(packageName(name));
        if (owner == null) {
            throw new AssertionError("No FI module for " + name);
        }
        return owner;
    }

    private static String packageName(String name) {
        int split = name.lastIndexOf('.');
        return split < 0 ? "<root>" : name.substring(0, split);
    }

    private boolean client(String pkg) {
        return segment(pkg, "client") || clientTrees.stream().anyMatch(root -> pkg.equals(root) || pkg.startsWith(root + "."));
    }

    private static boolean segment(String pkg, String segment) {
        return ("." + pkg + ".").contains("." + segment + ".");
    }

    private static String outer(String internalName) {
        int nested = internalName.indexOf('$');
        return internalName.substring(ROOT.length(), nested < 0 ? internalName.length() : nested).replace('/', '.');
    }

    private void scan(ClassReader reader, TooltipArchitectureSourcesTest sources) {
        String owner = outer(reader.getClassName());
        boolean shared = !TooltipArchitectureSourcesTest.platform(packageName(owner));
        Set<String> targets = classes.computeIfAbsent(owner, ignored -> new HashSet<>());
        reader.accept(new ClassVisitor(Opcodes.ASM9) {
            @Override
            public AnnotationVisitor visitAnnotation(String descriptor, boolean visible) {
                if (descriptor.equals("Lorg/spongepowered/asm/mixin/Mixin;")) {
                    if (!owner.startsWith("platform.mixin.")) {
                        throw new AssertionError("Mixin outside platform.mixin " + owner);
                    }
                    mixins.add(reader.getClassName());
                }
                return null;
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        // A writer keeps ASM visiting method bodies, annotations, descriptors and method handles.
        reader.accept(new ClassRemapper(new ClassWriter(0), new Remapper() {
            @Override
            public String map(String type) {
                // Even an inferred local variable or method return type can link a shared class to one node.
                if (shared && checkedTypes.add(type)) {
                    sources.checkType(owner, type);
                }
                if (type.startsWith("net/minecraft/client/") || type.startsWith("mezz/jei/gui/")
                    || type.startsWith("mezz/jei/api/gui/")) {
                    targets.add(CLIENT_API);
                }
                if (type.startsWith(ROOT)) {
                    String target = outer(type);
                    if (!owner.equals(target)) {
                        targets.add(target);
                    }
                }
                return type;
            }
        }), ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
    }

    private void checkEdges(String stage, Map<String, Set<String>> graph) {
        Map<String, Set<String>> modules = new TreeMap<>();
        Map<String, Set<String>> packages = new TreeMap<>();
        if (!graph.keySet().containsAll(List.of("JeiOptimize", "platform.ModEntrypoint", "core.ModInfo"))
            || !module("JeiOptimize").name.equals("entry") || !module("platform.ModEntrypoint").name.equals("entry")) {
            throw new AssertionError("Missing FI entry or foundation in " + stage);
        }
        graph.forEach((name, targets) -> {
            Module from = module(name);
            String source = packageName(name);
            for (String target : targets) {
                String destination = packageName(target);
                String edge = stage + " " + name + " -> " + target;
                if (!client(source) && (target.equals(CLIENT_API) || client(destination))) {
                    throw new AssertionError("R3 client code referenced from common code " + edge);
                }
                if (target.equals(CLIENT_API)) {
                    continue;
                }
                if (!graph.containsKey(target)) {
                    throw new AssertionError("Missing class " + edge);
                }
                if (!segment(source, "data") && segment(destination, "data")) {
                    throw new AssertionError("R5 runtime dependency on data generation " + edge);
                }
                if (!source.equals(destination)) {
                    packages.computeIfAbsent(source, ignored -> new HashSet<>()).add(destination);
                }
                Module to = module(target);
                if (!from.equals(to)) {
                    if (to.name.equals("entry") && from.level != to.level) {
                        throw new AssertionError("R2 entry dependency " + edge);
                    }
                    if (from.level < to.level || from.level == to.level && from.closed) {
                        throw new AssertionError("R1 layer dependency " + edge);
                    }
                    modules.computeIfAbsent(from.name, ignored -> new HashSet<>()).add(to.name);
                }
            }
        });
        checkCycles(graph);
        checkCycles(packages);
        checkCycles(modules);
        System.out.println("FI " + stage + " classes=" + graph.size() + ", dependencies="
            + graph.values().stream().flatMap(Set::stream).filter(n -> !n.equals(CLIENT_API)).count());
    }

    private static void checkCycles(Map<String, Set<String>> graph) {
        Set<String> done = new HashSet<>();
        for (String node : graph.keySet()) {
            visit(node, graph, new LinkedHashSet<>(), done);
        }
    }

    private static void visit(String node, Map<String, Set<String>> graph, Set<String> path, Set<String> done) {
        if (done.contains(node)) {
            return;
        }
        if (!path.add(node)) {
            throw new AssertionError("FI cycle: " + path + " -> " + node);
        }
        for (String target : graph.getOrDefault(node, Set.of())) {
            visit(target, graph, path, done);
        }
        path.remove(node);
        done.add(node);
    }
}

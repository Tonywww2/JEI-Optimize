package com.tonywww.jeioptimize;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** FI P0–P2. Scan each node's compiled main classes, including generated lambda and accessor edges. */
final class TooltipArchitectureTest {
    private static final String ROOT = "com/tonywww/jeioptimize/";
    private record Module(String name, int level, boolean closed) {}
    private final Map<String, Module> rules = new HashMap<>();
    private final Map<String, Set<String>> classes = new TreeMap<>();
    private final Map<String, Set<String>> modules = new TreeMap<>();

    static void verify() throws IOException {
        var test = new TooltipArchitectureTest();
        try (var input = TooltipArchitectureTest.class.getResourceAsStream("/architecture/layers.txt")) {
            if (input == null) {
                throw new AssertionError("Missing architecture/layers.txt");
            }
            test.readLayers(new String(input.readAllBytes(), StandardCharsets.UTF_8));
        }
        var location = JeiOptMixinPlugin.class.getProtectionDomain().getCodeSource().getLocation();
        Path base;
        try {
            base = Path.of(location.toURI()).resolve(ROOT);
        } catch (java.net.URISyntaxException e) {
            throw new IOException(e);
        }
        try (var files = Files.walk(base)) {
            for (Path file : files.filter(p -> p.toString().endsWith(".class")).toList()) {
                test.scan(new ClassReader(Files.readAllBytes(file)));
            }
        }
        if (!test.classes.containsKey("JeiOptimize") || !test.classes.containsKey("core.ModInfo")) {
            throw new AssertionError("Missing main classes in " + base);
        }
        test.checkEdges();
        checkCycles(test.classes);
        checkCycles(test.modules);
        System.out.println("FI architecture passed: classes=" + test.classes.size() + ", dependencies="
            + test.classes.values().stream().mapToInt(Set::size).sum() + ", R1=0, R2=0, cycles=0");
    }

    private void readLayers(String text) {
        int level = -1;
        boolean closed = false;
        for (String raw : text.lines().toList()) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\\s+");
            if ("layer".equals(parts[0])) {
                level++;
                closed = "closed".equals(parts[2]);
                continue;
            }
            Module module = new Module(parts[0], level, closed);
            for (int i = 1; i < parts.length; i++) {
                if (rules.put(parts[i], module) != null) {
                    throw new AssertionError("Duplicate FI mapping for " + parts[i]);
                }
            }
        }
    }

    private Module module(String name) {
        Module exact = rules.get(name);
        if (exact != null) {
            return exact;
        }
        int split = name.lastIndexOf('.');
        String pkg = split < 0 ? "<root>" : name.substring(0, split);
        if (rules.containsKey(pkg)) {
            return rules.get(pkg);
        }
        while (true) {
            Module subtree = rules.get(pkg + "..");
            if (subtree != null) {
                return subtree;
            }
            int parent = pkg.lastIndexOf('.');
            if (parent < 0) {
                throw new AssertionError("No FI module for " + name);
            }
            pkg = pkg.substring(0, parent);
        }
    }

    private static String outer(String internalName) {
        int nested = internalName.indexOf('$');
        return internalName.substring(ROOT.length(), nested < 0 ? internalName.length() : nested).replace('/', '.');
    }

    private void scan(ClassReader reader) {
        String owner = outer(reader.getClassName());
        Set<String> targets = classes.computeIfAbsent(owner, ignored -> new HashSet<>());
        // A writer keeps ASM visiting method bodies, annotations, descriptors and method handles.
        reader.accept(new ClassRemapper(new ClassWriter(0), new Remapper() {
            @Override
            public String map(String type) {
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

    private void checkEdges() {
        classes.forEach((name, targets) -> {
            Module from = module(name);
            for (String target : targets) {
                Module to = module(target);
                if (from.equals(to)) {
                    continue;
                }
                String edge = name + " -> " + target;
                if (to.name.equals("entry") && from.level != to.level) {
                    throw new AssertionError("R2 entry dependency: " + edge);
                }
                if (from.level < to.level || from.level == to.level && from.closed) {
                    throw new AssertionError("R1 layer dependency: " + edge);
                }
                modules.computeIfAbsent(from.name, ignored -> new HashSet<>()).add(to.name);
            }
        });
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

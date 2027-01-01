package com.tonywww.jeioptimize.platform.index.client;

import com.tonywww.jeioptimize.platform.jei.selection.JecIndexContract;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InsnNode;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.zip.ZipFile;

public final class TooltipJecSearchBuildTest {
    private static final class Tree {
        final List<Object> elements = new ArrayList<>();
        final List<String> keys = new ArrayList<>();
        boolean fail;

        static void put(Object tree, String key, Object value) {
            Tree receiver = (Tree) tree;
            receiver.keys.add(key);
            if (receiver.fail) throw new IllegalStateException("partial insert");
            receiver.elements.add(value);
        }
    }

    private static final class Fixture {
        final ArrayDeque<Runnable> pending = new ArrayDeque<>();
        boolean current = true;
        final JecTreeWriter writer = new JecTreeWriter(
            task -> CompletableFuture.runAsync(task, pending::add), () -> current);
        final Tree original = new Tree();
        final Tree staged = new Tree();
        final JecTreeWriter.Route route = writer.attach(original, staged, Tree::put);
    }

    public static void main(String[] args) throws IOException {
        var opaque = new Object() {
            @Override public String toString() { throw new AssertionError("dereferenced entry"); }
            @Override public int hashCode() { throw new AssertionError("hashed entry"); }
        };
        Object other = new Object();
        var f = new Fixture();
        f.writer.begin();
        check(f.route.write("铁", opaque) == null && f.route.write("铁", other) == null, "capture");
        f.writer.end();
        f.writer.begin();
        f.route.write("ingot", opaque);
        f.writer.end();
        check(f.pending.size() == 1 && !f.writer.finish(), "one writer across slices");
        f.pending.remove().run();
        check(!f.writer.finish() && f.pending.size() == 1, "preserve queued order");
        f.pending.remove().run();
        check(f.writer.finish() && f.route.read() == f.staged && f.original.elements.isEmpty(), "publish");
        check(f.staged.keys.equals(List.of("铁", "铁", "ingot")) && f.staged.elements.get(0) == opaque
            && f.staged.elements.get(1) == other && f.staged.elements.get(2) == opaque, "order and multiplicity");
        check(f.route.write("after", other) == f.staged, "dynamic add uses published tree");

        for (String scenario : List.of("early", "changed", "cancel", "worker", "outside")) {
            var failed = new Fixture();
            failed.writer.begin();
            failed.route.write("a", opaque);
            failed.route.write("b", other);
            failed.writer.end();
            switch (scenario) {
                case "early" -> check(failed.route.read() == failed.original, "first read");
                case "changed" -> failed.current = false;
                case "cancel" -> failed.writer.cancel();
                case "worker" -> {
                    failed.staged.fail = true;
                    failed.pending.remove().run();
                }
                case "outside" -> check(failed.route.write("extra", other) == failed.original, "dynamic write");
            }
            check(failed.writer.finish(), scenario + " fallback ready");
            while (!failed.pending.isEmpty()) failed.pending.remove().run();
            check(failed.route.read() == failed.original && failed.original.keys.equals(List.of("a", "b"))
                && failed.original.elements.get(0) == opaque && failed.original.elements.get(1) == other,
                scenario + " replay exactly once");
        }
        var full = new Fixture();
        full.writer.begin();
        for (int i = 0; i < 8192; i++) full.route.write("x", opaque);
        check(!full.writer.canCapture(), "bounded producer");
        full.pending.remove().run();
        check(full.writer.canCapture(), "writer progress releases capacity");
        full.writer.end();
        while (!full.pending.isEmpty()) full.pending.remove().run();
        check(full.writer.finish() && full.staged.keys.size() == 8192, "bounded tail preserved");

        for (String path : args) verifyArchive(Path.of(path));
        System.out.println("TooltipJecSearchBuildTest passed");
    }

    private static void verifyArchive(Path path) throws IOException {
        try (var jar = new ZipFile(path.toFile());
             var loader = new URLClassLoader(new URL[]{path.toUri().toURL()}, null)) {
            var storage = read(jar, "me.towdium.jecharacters.JechSearchStorage");
            String name = "dev.vfyjxf.phonin.search.TreeSearcher";
            var tree = read(jar, name);
            check(JecIndexContract.supports(storage, key -> key.equals(name) ? tree : null), "JEC forwarding ABI");
            check(JecSearchBuild.verifiedClasses(Class.forName(name, false, loader)), "JEC insertion classes");
            tree.methods.stream().filter(method -> method.name.equals("put")).findFirst().orElseThrow()
                .instructions.insert(new InsnNode(Opcodes.NOP));
            check(!JecIndexContract.supports(storage, key -> tree), "unknown writer rejected");
        } catch (ClassNotFoundException missing) {
            throw new IOException(missing);
        }
    }

    private static ClassNode read(ZipFile archive, String name) throws IOException {
        try (var stream = archive.getInputStream(archive.getEntry(name.replace('.', '/') + ".class"))) {
            ClassNode node = new ClassNode();
            new ClassReader(stream).accept(node, 0);
            return node;
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}

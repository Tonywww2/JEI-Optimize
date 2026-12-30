package com.tonywww.jeioptimize;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Raw FI source checks complement the dependency graph of each compiled Stonecutter node. */
final class TooltipArchitectureSourcesTest {
    private static final String BASE = TooltipArchitectureSourcesTest.class.getPackageName();
    private static final Pattern CLIENT_API = Pattern.compile("\\b(?:net\\.minecraft\\.client|mezz\\.jei\\.(?:api\\.)?gui)\\.");
    private final Map<String, String> declarations = new HashMap<>();
    private final Map<String, JavaFile> main = new TreeMap<>();
    private final Map<String, List<String>> peers = new HashMap<>();
    private final Pattern versionSpecific;

    TooltipArchitectureSourcesTest(List<String> versionRules) {
        List<String> expressions = versionRules.stream().map(String::strip)
            .filter(line -> !line.isEmpty() && !line.startsWith("#")).toList();
        if (expressions.isEmpty()) {
            throw new AssertionError("Missing FI version rules");
        }
        versionSpecific = Pattern.compile(String.join("|", expressions), Pattern.CASE_INSENSITIVE);
    }

    Map<String, Set<String>> graph(Path root) throws IOException {
        readTree(root.resolve("src/main/java"), true);
        readTree(root.resolve("src/test/java"), false);
        Map<String, Set<String>> graph = new TreeMap<>();
        main.forEach((name, file) -> graph.put(name, references(name, file)));
        return graph;
    }

    private void readTree(Path base, boolean production) throws IOException {
        try (var files = Files.walk(base)) {
            for (Path path : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String relative = base.relativize(path).toString().replace('\\', '/');
                String raw = Files.readString(path);
                JavaFile file = new JavaFile(relative, raw);
                String pkg = file.relativePackage();
                if (pkg == null || !relative.equals(file.declaredPackage.replace('.', '/') + "/" + path.getFileName())) {
                    throw new AssertionError("FI package and directory disagree at " + path);
                }
                if (!platform(pkg)) {
                    checkVersion(raw, relative);
                }
                if (relative.endsWith("/package-info.java")) {
                    continue;
                }
                String name = file.primaryClass();
                if (name == null || file.topLevelTypes.size() != 1) {
                    throw new AssertionError("Expected one matching top-level type at " + path);
                }
                String previous = declarations.putIfAbsent(name, path.toString());
                if (previous != null) {
                    throw new AssertionError("Duplicate FI type " + name + " in " + previous + " and " + path);
                }
                if (production) {
                    main.put(name, file);
                    peers.computeIfAbsent(pkg, ignored -> new ArrayList<>()).add(name);
                }
            }
        }
    }

    void checkType(String owner, String type) {
        if (versionSpecific.matcher(type).find()) {
            throw new AssertionError("R4 " + owner + " links to version-specific type " + type);
        }
    }

    private void checkVersion(String raw, String path) {
        int line = 0;
        for (String text : raw.split("\\R")) {
            line++;
            Matcher violation = versionSpecific.matcher(text);
            if (violation.find()) {
                throw new AssertionError("R4 " + path + ":" + line + " move '" + violation.group() + "' to platform");
            }
        }
    }

    private Set<String> references(String name, JavaFile file) {
        Set<String> targets = new TreeSet<>();
        Set<String> imported = new HashSet<>();
        for (Import imp : file.imports) {
            String type = imp.name();
            if (!imp.isStatic()) {
                imported.add(simpleName(type));
            }
            if (CLIENT_API.matcher(type).find()) {
                targets.add(TooltipArchitectureTest.CLIENT_API);
            }
            if (!type.startsWith(BASE + ".")) {
                continue;
            }
            if (imp.wildcard() && !imp.isStatic()) {
                throw new AssertionError("Use an explicit project import at " + file.path);
            }
            String target = resolve(type.substring(BASE.length() + 1));
            if (target == null) {
                throw new AssertionError("Unresolved FI import " + type + " at " + file.path);
            }
            targets.add(target);
        }
        if (CLIENT_API.matcher(file.body).find()) {
            targets.add(TooltipArchitectureTest.CLIENT_API);
        }
        Matcher qualified = FQN.matcher(file.body);
        while (qualified.find()) {
            String target = resolve(qualified.group(1).replaceAll("\\s", "").substring(1));
            if (target != null) {
                targets.add(target);
            }
        }
        for (String peer : peers.get(file.relativePackage())) {
            String simple = simpleName(peer);
            if (!file.allTypes.contains(simple) && !imported.contains(simple)
                && Pattern.compile("(?<![\\w$.])" + Pattern.quote(simple) + "(?![\\w$])").matcher(file.body).find()) {
                targets.add(peer);
            }
        }
        targets.remove(name);
        return targets;
    }

    private String resolve(String name) {
        while (!main.containsKey(name)) {
            int split = name.lastIndexOf('.');
            if (split < 0) {
                return null;
            }
            name = name.substring(0, split);
        }
        return name;
    }

    private static String simpleName(String name) {
        return name.substring(name.lastIndexOf('.') + 1);
    }

    static boolean platform(String pkg) {
        return pkg.equals("platform") || pkg.startsWith("platform.");
    }

    // FI source lexer. Preserve inactive Stonecutter blocks and blank literals and ordinary comments.
    private static String code(String text) {
        char[] out = text.toCharArray();
        strip(text, 0, text.length(), out, false);
        return new String(out);
    }

    private static void strip(String text, int i, int end, char[] out, boolean nested) {
        while (i < end) {
            char c = text.charAt(i);
            if (text.startsWith("//", i)) {
                int j = text.indexOf('\n', i);
                j = j < 0 || j > end ? end : j;
                blank(out, i, j);
                i = j;
            } else if (nested && text.startsWith("/^", i)) {
                int j = text.indexOf("^/", i + 2);
                j = j < 0 || j + 2 > end ? end : j + 2;
                blank(out, i, j);
                i = j;
            } else if (text.startsWith("/*", i)) {
                int j = text.indexOf("*/", i + 2);
                if (j < 0 || j + 2 > end) {
                    blank(out, i, end);
                    return;
                }
                char first = i + 2 < j ? text.charAt(i + 2) : '*';
                String after = text.substring(j + 2, Math.min(j + 5, text.length()));
                if (first != '*' && first != '?' && (after.equals("//" + "?") || after.equals("/*" + "?"))) {
                    blank(out, i, i + 2);
                    blank(out, j, j + 2);
                    strip(text, i + 2, j, out, true);
                } else {
                    blank(out, i, j + 2);
                }
                i = j + 2;
            } else if (text.startsWith("\"\"\"", i)) {
                int j = i + 3;
                while (j < end && !text.startsWith("\"\"\"", j)) {
                    j += text.charAt(j) == '\\' ? 2 : 1;
                }
                blank(out, i + 3, Math.min(j, end));
                i = j + 3;
            } else if (c == '"' || c == '\'') {
                int j = i + 1;
                while (j < end && text.charAt(j) != c && text.charAt(j) != '\n') {
                    j += text.charAt(j) == '\\' ? 2 : 1;
                }
                blank(out, i + 1, Math.min(j, end));
                i = j + 1;
            } else {
                i++;
            }
        }
    }

    private static void blank(char[] out, int from, int to) {
        for (int k = from; k < to && k < out.length; k++) {
            if (out[k] != '\n' && out[k] != '\r') {
                out[k] = ' ';
            }
        }
    }

    private static final String IDENT = "[A-Za-z_$][A-Za-z0-9_$]*";
    private static final Pattern PACKAGE = Pattern.compile("^\\s*package\\s+([\\w.]+)\\s*;", Pattern.MULTILINE);
    private static final Pattern IMPORT = Pattern.compile("^[ \\t]*import\\s+(static\\s+)?([\\w$.]+?)(\\.\\*)?\\s*;", Pattern.MULTILINE);
    private static final Pattern TYPE = Pattern.compile("(?<![\\w$.@])(class|interface|enum)\\s+(" + IDENT + ")|(?<![\\w$.])record\\s+(" + IDENT + ")\\s*[(<]");
    private static final Pattern FQN = Pattern.compile("\\b" + Pattern.quote(BASE) + "((?:\\s*\\.\\s*" + IDENT + ")+)");

    private record Import(String name, boolean isStatic, boolean wildcard) {
    }

    /** One Java file: its package, its types and its imports. Names relative to {@link #BASE}. */
    private static final class JavaFile {
        final String path;
        final String declaredPackage;
        final List<String> topLevelTypes = new ArrayList<>();
        final Set<String> allTypes = new HashSet<>();
        final List<Import> imports = new ArrayList<>();
        /** The code without the package and import statements: where uses are searched. */
        final String body;

        JavaFile(String path, String text) {
            this.path = path;
            String code = code(text);
            Matcher pkg = PACKAGE.matcher(code);
            this.declaredPackage = pkg.find() ? pkg.group(1) : null;
            char[] body = code.toCharArray();
            if (declaredPackage != null) {
                blank(body, pkg.start(), pkg.end());
            }
            Matcher imp = IMPORT.matcher(code);
            while (imp.find()) {
                imports.add(new Import(imp.group(2), imp.group(1) != null, imp.group(3) != null));
                blank(body, imp.start(), imp.end());
            }
            this.body = new String(body);
            int[] depth = depths(code);
            Matcher type = TYPE.matcher(code);
            while (type.find()) {
                String name = type.group(2) != null ? type.group(2) : type.group(3);
                allTypes.add(name);
                if (depth[type.start()] == 0) {
                    topLevelTypes.add(name);
                }
            }
        }

        /** The package relative to {@link #BASE}, or null when the file is not in the mod's package. */
        String relativePackage() {
            if (declaredPackage == null) {
                return null;
            }
            if (declaredPackage.equals(BASE)) {
                return "";
            }
            return declaredPackage.startsWith(BASE + ".") ? declaredPackage.substring(BASE.length() + 1) : null;
        }

        /** The file's own class (named like the file), relative; null for package-info and the like. */
        String primaryClass() {
            String stem = path.substring(path.lastIndexOf('/') + 1).replaceFirst("\\.java$", "");
            String pkg = relativePackage();
            if (pkg == null || !topLevelTypes.contains(stem)) {
                return null;
            }
            return pkg.isEmpty() ? stem : pkg + "." + stem;
        }
    }

    /** Brace depth before every offset of the code. */
    private static int[] depths(String code) {
        int[] depth = new int[code.length() + 1];
        int d = 0;
        for (int i = 0; i < code.length(); i++) {
            depth[i] = d;
            char c = code.charAt(i);
            if (c == '{') {
                d++;
            } else if (c == '}') {
                d--;
            }
        }
        depth[code.length()] = d;
        return depth;
    }
}

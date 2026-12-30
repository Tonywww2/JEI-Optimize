package com.tonywww.jeioptimize.platform.jei.selection;

import com.tonywww.jeioptimize.core.ModInfo;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Mixin selection precedes loader config registration. Read the generated boolean keys once. */
final class EarlyMixinConfig {
    private EarlyMixinConfig() {
    }

    static boolean get(String path, boolean fallback) {
        return Holder.BOOLEANS.getOrDefault(path, fallback);
    }

    private static final class Holder {
        static final Map<String, Boolean> BOOLEANS = load(Path.of("config"));
    }

    static Map<String, Boolean> load(Path directory) {
        Path file = directory.resolve(ModInfo.CLIENT_CONFIG);
        try {
            // The loader copies the legacy file later. Only a confirmed absence permits fallback.
            if (Files.notExists(file)) {
                file = directory.resolve(ModInfo.LEGACY_CLIENT_CONFIG);
            }
            if (Files.isRegularFile(file) && Files.isReadable(file)) {
                return parse(Files.readAllLines(file));
            }
        } catch (IOException | RuntimeException error) {
            LogManager.getLogger(ModInfo.MOD_ID).debug("Could not read early Mixin flags from {}", file, error);
        }
        return Map.of();
    }

    static Map<String, Boolean> parse(List<String> lines) {
        Map<String, Boolean> values = new HashMap<>();
        String prefix = "";
        for (String raw : lines) {
            int comment = raw.indexOf('#');
            String line = (comment < 0 ? raw : raw.substring(0, comment)).trim();
            if (line.startsWith("\uFEFF")) {
                line = line.substring(1).trim();
            }
            if (line.startsWith("[")) {
                prefix = line.endsWith("]") ? line.substring(1, line.length() - 1).trim() + "." : "?";
                continue;
            }
            int equals = line.indexOf('=');
            if (equals <= 0) {
                continue;
            }
            String value = line.substring(equals + 1).trim();
            if ("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)) {
                values.put(prefix + line.substring(0, equals).trim(), Boolean.parseBoolean(value));
            }
        }
        return Map.copyOf(values);
    }
}

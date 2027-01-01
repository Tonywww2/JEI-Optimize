package com.tonywww.jeioptimize.compat.configured.client;

import java.nio.file.Path;
import java.util.function.Supplier;

/** Configured can edit only local files. JEI exposes its known pathless schema through a throwing adapter. */
public final class ConfiguredJeiFiles {
    private static final String ADAPTER = "mezz.jei.common.config.ConfigManagerAdapter$ConfigFile";

    private ConfiguredJeiFiles() {}

    public static boolean hasLocalPath(Object file, Supplier<Path> readPath) {
        if (!ADAPTER.equals(file.getClass().getName())) {
            return true; // Leave other JEI file implementations completely untouched.
        }
        try {
            readPath.get();
            return true;
        } catch (IllegalStateException failure) {
            // Only JEI's own Optional.orElseThrow supplier denotes "no path". Delegate failures must surface.
            StackTraceElement[] trace = failure.getStackTrace();
            if (failure.getClass() == IllegalStateException.class && trace.length > 0
                && ADAPTER.equals(trace[0].getClassName()) && "lambda$getPath$0".equals(trace[0].getMethodName())
                && failure.getMessage() != null && failure.getMessage().startsWith("Config schema is inactive: ")) {
                return false;
            }
            throw failure;
        }
    }
}

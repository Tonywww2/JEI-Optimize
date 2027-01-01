package com.tonywww.jeioptimize.platform.compat.kubejs;

import java.util.regex.Pattern;

/** Necessary conditions only. The caller must still run the actual KubeJS predicate on survivors. */
public record ItemIdPattern(String namespace, String prefix, String infix) {
    private static final Pattern SUPPORTED = Pattern.compile(
        "\\^?([a-z0-9_-]++):([a-z0-9_/-]*+)(?:\\.\\*([a-z0-9_/-]++))?(?:\\.\\*)?\\$?");

    public static ItemIdPattern parse(Pattern pattern) {
        if (pattern == null || pattern.flags() != 0 || pattern.pattern().length() > 256) {
            return null;
        }
        var matcher = SUPPORTED.matcher(pattern.pattern());
        return matcher.matches() ? new ItemIdPattern(matcher.group(1), matcher.group(2), matcher.group(3)) : null;
    }

    public boolean possible(String actualNamespace, String path) {
        // find() may start inside the namespace. E.g. "storage:" also matches "refinedstorage:".
        // A modded identifier containing a second separator is outside the proven grammar.
        if (actualNamespace.indexOf(':') >= 0 || path.indexOf(':') >= 0) return true;
        return actualNamespace.endsWith(namespace) && path.startsWith(prefix)
            && (infix == null || path.contains(infix));
    }
}

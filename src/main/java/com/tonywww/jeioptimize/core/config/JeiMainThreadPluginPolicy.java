package com.tonywww.jeioptimize.core.config;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.regex.Pattern;

public final class JeiMainThreadPluginPolicy {
    public static final List<String> DEFAULT_PLUGIN_IDS = List.of(
        "alexscaves:alexscaves",
        "experienceobelisk:jei_plugin",
        "collectorsreap:jei_plugin",
        "theurgy:jei_plugin",
        "productivetrees:productivetrees"
    );

    private static final Pattern ENTRY_PATTERN = Pattern.compile(
        "[a-z0-9_.-]+(?::[a-z0-9/._-]+)?"
    );

    private JeiMainThreadPluginPolicy() {
    }

    public static boolean requiresMainThread(String pluginUid, String phase, boolean fontMeasurementRequiresMainThread) {
        return requiresMainThread(pluginUid, phase, () -> fontMeasurementRequiresMainThread);
    }

    public static boolean requiresMainThread(String pluginUid, String phase, BooleanSupplier needsClientFont) {
        if (pluginUid == null || "blue_skies:jei_plugin".equals(pluginUid)
            || "delightful:jei_plugin".equals(pluginUid)) {
            return true;
        }
        if ("jei:minecraft".equals(pluginUid) && "Registering ingredients".equals(phase)) {
            return true;
        }
        if (("jei:forge_gui".equals(pluginUid) || "jei:neoforge_gui".equals(pluginUid))
            && "Registering Runtime".equals(phase)) {
            return true;
        }
        // These plugins remove runtime ingredients while registering their recipes.
        if ("Registering recipes".equals(phase) && ("enderio:base".equals(pluginUid)
            || "sgjourney:jei_plugin".equals(pluginUid) || "evolvedmekanism:jei_plugin".equals(pluginUid))) {
            return true;
        }
        // Categories measure text while building their UI, and Occultism lays out ritual text during recipe
        // registration. Both stay on the client thread on Minecraft 26.1+, where measuring can upload glyphs,
        // and wherever the font's text measurement has been replaced by a render-thread-only engine.
        return ("Registering categories".equals(phase)
            || "occultism:jei".equals(pluginUid) && "Registering recipes".equals(phase))
            && needsClientFont.getAsBoolean();
    }

    static boolean isValidEntry(Object value) {
        return value instanceof String entry && ENTRY_PATTERN.matcher(entry.trim()).matches();
    }

    static Set<String> normalizeEntries(Collection<? extends String> entries) {
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String entry : entries) {
            String trimmed = entry.trim();
            if (ENTRY_PATTERN.matcher(trimmed).matches()) {
                normalized.add(trimmed);
            }
        }
        return Set.copyOf(normalized);
    }

    static boolean matches(String pluginUid, Collection<String> configuredEntries) {
        if (configuredEntries.contains(pluginUid)) {
            return true;
        }
        int separator = pluginUid.indexOf(':');
        return separator > 0 && configuredEntries.contains(pluginUid.substring(0, separator));
    }
}

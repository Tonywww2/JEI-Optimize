package com.tonywww.jeioptimize.core.capability;

public final class JeiOptCompatibilityState {
    public enum Publication { UNSUPPORTED, LEGACY, MODERN }

    /** Chosen once from the whole startup ABI, before any JEI class is initialized. */
    public record Startup(boolean lifecycle, boolean callbackRouting, Publication publication) {
        public boolean supported() {
            return lifecycle && callbackRouting && publication != Publication.UNSUPPORTED;
        }
    }

    private static volatile java.util.Map<String, String> emptyCallbacks = java.util.Map.of();

    public static void setEmptyCallbacks(java.util.Map<String, String> callbacks) {
        emptyCallbacks = java.util.Map.copyOf(callbacks);
    }

    public static String emptyCallback(String title) {
        return title == null ? null : emptyCallbacks.get(title);
    }

    public static boolean foreignStartupId(String value) {
        if (value == null) return false;
        String normalized = value.toLowerCase(java.util.Locale.ROOT)
            .replace(" ", "").replace("-", "").replace("_", "");
        return normalized.equals("jeasync") || normalized.equals("jeiasync")
            || normalized.equals("justenoughasync") || normalized.equals("justenoughitemsasync");
    }

    private static volatile Startup startup = new Startup(false, false, Publication.UNSUPPORTED);
    private static volatile boolean startupHooksEnabled;
    private static volatile boolean pluginTimerEndSupported;
    private static volatile boolean deferredVisibilitySupported;
    private static volatile boolean overlappedTextSupported;
    private static volatile boolean candidateConsumer;

    public static void registerCandidateConsumer() {
        candidateConsumer = true;
    }

    public static boolean hasCandidateConsumer() {
        return candidateConsumer;
    }
    private record Tooltip(char prefix, boolean trimStrings) {}
    private static volatile Tooltip tooltip = new Tooltip((char) 0, false);
    private static volatile char sharedTextPrefix;

    private JeiOptCompatibilityState() {
    }

    public static void setStartupContract(Startup contract) {
        startup = contract;
        startupHooksEnabled = contract.supported();
    }

    public static boolean modernRuntimePublication() {
        return startup.publication() == Publication.MODERN;
    }

    public static boolean isAsyncStartupSupported() {
        return startupHooksEnabled && startup.supported();
    }

    /** A late veto is allowed. An isolated hook cannot enable an unsupported combination. */
    public static void setAsyncStartupSupported(boolean supported) {
        startupHooksEnabled = supported;
    }

    public static boolean isPluginTimerEndSupported() {
        return pluginTimerEndSupported;
    }

    public static void setPluginTimerEndSupported(boolean supported) {
        pluginTimerEndSupported = supported;
    }

    public static boolean isDeferredVisibilitySupported() {
        return deferredVisibilitySupported;
    }

    public static void setDeferredVisibilitySupported(boolean supported) {
        deferredVisibilitySupported = supported;
    }

    public static boolean isOverlappedTextSupported() {
        return overlappedTextSupported;
    }

    public static void setOverlappedTextSupported(boolean supported) {
        overlappedTextSupported = supported;
    }

    public static char tooltipPrefix() {
        return tooltip.prefix();
    }

    public static boolean trimTooltipStrings() {
        return tooltip.trimStrings();
    }

    public static void setTooltipContract(char prefix, boolean trimStrings) {
        tooltip = new Tooltip(prefix, trimStrings);
    }

    /** On unless {@code -Djet.tooltipTextDedup=false} is set. */
    public static boolean shareTooltipTexts() {
        return !"false".equalsIgnoreCase(System.getProperty("jet.tooltipTextDedup"));
    }

    /** The prefix whose native index stores equal texts once, or 0. JEI uses 0 for the search without a prefix. */
    public static char sharedTextPrefix() {
        return sharedTextPrefix;
    }

    public static void setSharedTextPrefix(char prefix) {
        sharedTextPrefix = prefix;
    }
}

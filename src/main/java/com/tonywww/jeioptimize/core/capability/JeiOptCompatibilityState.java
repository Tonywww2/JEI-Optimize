package com.tonywww.jeioptimize.core.capability;

public final class JeiOptCompatibilityState {
    public enum Publication { UNSUPPORTED, LEGACY, MODERN }

    /** Chosen once from the whole startup ABI, before any JEI class is initialized. */
    public record Startup(boolean lifecycle, boolean callbackRouting, Publication publication) {
        public boolean supported() {
            return lifecycle && callbackRouting && publication != Publication.UNSUPPORTED;
        }
    }

    private static volatile Startup startup = new Startup(false, false, Publication.UNSUPPORTED);
    private static volatile boolean startupHooksEnabled;
    private static volatile boolean pluginTimerEndSupported;
    private static volatile boolean deferredVisibilitySupported;
    private record Tooltip(char prefix, boolean trimStrings) {}
    private static volatile Tooltip tooltip = new Tooltip((char) 0, false);
    private static volatile char sharedTextPrefix;

    private JeiOptCompatibilityState() {
    }

    public static void setStartupContract(Startup contract) {
        startup = contract;
        startupHooksEnabled = contract.supported();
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

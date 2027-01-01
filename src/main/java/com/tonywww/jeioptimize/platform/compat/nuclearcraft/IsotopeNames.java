package com.tonywww.jeioptimize.platform.compat.nuclearcraft;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** One hideFuelAndIsotopeVariants invocation. Check the source list on every call as in the plugin. */
public final class IsotopeNames {
    private static final MethodHandle READER = lookup();
    private final List<?> isotopes;
    private final String[] suffixes;
    private final Set<String> names = new HashSet<>();

    IsotopeNames(List<?> isotopes, String[] suffixes) {
        this.isotopes = new ArrayList<>(isotopes);
        this.suffixes = suffixes.clone();
        for (Object value : this.isotopes) {
            String isotope = (String) value;
            names.add(isotope);
            for (String suffix : this.suffixes) {
                names.add(isotope + suffix);
            }
        }
    }

    private static MethodHandle lookup() {
        try {
            Class<?> materials = Class.forName("igentuman.nc.content.materials.Materials", false,
                IsotopeNames.class.getClassLoader());
            return MethodHandles.lookup().findStatic(materials, "isotopes", MethodType.methodType(List.class));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            return null;
        }
    }

    public static IsotopeNames current(IsotopeNames previous, String[] suffixes) throws Throwable {
        if (READER == null) {
            return null;
        }
        // Propagate exceptions from the plugin just as its original invokestatic would.
        List<?> source = (List<?>) READER.invokeExact();
        if (previous != null && previous.isotopes.equals(source) && Arrays.equals(previous.suffixes, suffixes)) {
            return previous;
        }
        return new IsotopeNames(source, suffixes);
    }

    public boolean contains(String name) {
        return names.contains(name);
    }
}

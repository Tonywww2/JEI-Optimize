package com.tonywww.jeioptimize.platform.recipe.client;

import com.tonywww.jeioptimize.core.diagnostics.client.StartupProfile;

import java.util.Collection;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * One synchronous JEI category enumeration. Nothing here decides visibility: the live
 * sorting config still handles every query and can replace its snapshot at any time.
 */
public final class CategoryProjection implements AutoCloseable {
    private static final ThreadLocal<CategoryProjection> ACTIVE = new ThreadLocal<>();
    private static final Class<?> IMMUTABLE_LIST = Stream.empty().toList().getClass();
    private final CategoryProjection parent;
    private final Object owner;
    private final List<?> types;
    private final boolean enabled;
    private final boolean reusable;
    private final StartupProfile.Phase timing;
    private Object config;
    private List<String> names;
    private java.util.IdentityHashMap<Object, Object> categoryTypes;
    private java.util.IdentityHashMap<Object, String> categoryNames;
    private boolean projecting;
    private int reads, builds, hits, snapshots;

    private CategoryProjection(Object owner, List<?> types, boolean enabled) {
        this.parent = ACTIVE.get();
        this.owner = owner;
        this.types = types;
        this.enabled = enabled && types.getClass() == IMMUTABLE_LIST;
        this.reusable = this.enabled && stableTypes(types);
        this.timing = StartupProfile.phase("category-visibility");
        ACTIVE.set(this);
    }

    public static CategoryProjection open(Object owner, List<?> types) {
        return new CategoryProjection(owner, types, Supported.ENABLED);
    }

    static CategoryProjection open(Object owner, List<?> types, boolean enabled) {
        return new CategoryProjection(owner, types, enabled);
    }

    private static boolean stableTypes(List<?> types) {
        for (Object type : types) {
            if (type == null || !type.getClass().isRecord()) return false;
            String impl = type.getClass().getName();
            if (!impl.equals("mezz.jei.api.recipe.types.IRecipeType$JeiRecipeType")
                && !impl.equals("mezz.jei.api.recipe.types.IRecipeHolderType$JeiRecipeHolderType")) return false;
        }
        return true;
    }

    /** Defer querying the loader until a live manager actually enumerates its categories. */
    private static final class Supported {
        static final boolean ENABLED = supported();
        static boolean supported() {
            //? if >=26.1 {
            /*try {
                var list = net.neoforged.fml.ModList.get();
                return list.getModContainerById("jei").map(c -> c.getModInfo().getVersion().toString())
                    .filter("29.43.0.106"::equals).isPresent()
                    && list.getModContainerById("mezz_config").map(c -> c.getModInfo().getVersion().toString())
                    .filter("0.6.8"::equals).isPresent()
                    && Boolean.getBoolean("jet.experimentalCategoryNames")
                    && !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableCategoryNames");
            } catch (RuntimeException | LinkageError unavailable) {
                return false;
            }
            *///?} else {
            return false;
            //?}
        }
    }

    static CategoryProjection activeFor(Object owner, Collection<?> types) {
        CategoryProjection scope = ACTIVE.get();
        return scope != null && scope.owner == owner && scope.types == types && !scope.projecting ? scope : null;
    }

    public static CategoryProjection current(Object owner, Collection<?> types, Object config) {
        CategoryProjection scope = activeFor(owner, types);
        if (scope == null || config == null || !config.getClass().getName().equals("net.mezzdev.config.sorting.SortingConfig")) {
            return null;
        }
        if (scope.config != config) {
            scope.config = config;
            scope.names = null;
        }
        return scope;
    }

    public static void observeType(Object category, Object type) {
        CategoryProjection scope = ACTIVE.get();
        if (scope == null) return;
        if (scope.categoryTypes == null) scope.categoryTypes = new java.util.IdentityHashMap<>();
        scope.categoryTypes.put(category, type);
    }

    public static boolean observeName(Object owner, Object type, String name) {
        CategoryProjection scope = ACTIVE.get();
        if (scope == null || scope.owner != owner) return false;
        if (scope.categoryNames == null) scope.categoryNames = new java.util.IdentityHashMap<>();
        scope.categoryNames.put(type, name);
        return true;
    }

    public String nameOf(Object category) {
        if (categoryTypes == null || categoryNames == null) return "unresolved/category";
        return categoryNames.getOrDefault(categoryTypes.get(category), "unresolved/category");
    }

    public List<String> project(Supplier<List<String>> original) {
        reads++;
        if (reusable && names != null) {
            hits++;
            return names;
        }
        projecting = true;
        try {
            builds++;
            List<String> next = original.get();
            if (enabled && next.size() == types.size() && next.getClass() == IMMUTABLE_LIST) {
                // Third-party types must still execute every getter. Only stabilize the
                // resulting strings if the whole ordered projection is still identical.
                if (names != null && names.equals(next)) {
                    hits++;
                    return names;
                }
                names = next;
            } else {
                names = null;
            }
            return next;
        } finally {
            projecting = false;
        }
    }

    public static void snapshotBuilt(Object config) {
        CategoryProjection scope = ACTIVE.get();
        if (scope != null && scope.config == config) scope.snapshots++;
    }

    @Override
    public void close() {
        if (parent == null) ACTIVE.remove();
        else ACTIVE.set(parent);
        if (timing != null) {
            timing.count = reads;
            timing.detail = "types=" + types.size() + " builds=" + builds + " hits=" + hits
                + " snapshots=" + snapshots + " eligible=" + (enabled ? 1 : 0) + " immutable=" + (reusable ? 1 : 0);
            timing.close();
        }
    }
}

package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.util.Set;

import static com.tonywww.jeioptimize.platform.jei.selection.MixinRequirements.*;

/** Bytecode checks for supported JEI filter constructors, search backends and tooltip settings. */
final class FilterMixinContracts {
    private FilterMixinContracts() {
    }

    // The ten-argument filter constructor predates the manager parameter on both
    // insertion methods. Its descriptor alone cannot distinguish early JEI 15.20.
    static boolean hasSearchWriteContract(ClassNode search, boolean requireBulk) {
        if (search == null || (search.access & Opcodes.ACC_INTERFACE) == 0) {
            return false;
        }
        boolean add = false;
        boolean bulk = false;
        for (MethodNode method : search.methods) {
            if ((method.access & (Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC)) != Opcodes.ACC_PUBLIC) {
                continue;
            }
            if (method.name.equals("add") && method.desc.equals(
                "(Lmezz/jei/gui/ingredients/IListElementInfo;Lmezz/jei/api/runtime/IIngredientManager;)V")) {
                add = true;
            } else if (method.name.equals("addAll") && method.desc.equals(
                "(Ljava/util/Collection;Lmezz/jei/api/runtime/IIngredientManager;)V")) {
                bulk = true;
            }
        }
        return add && (!requireBulk || bulk);
    }

    static boolean hasNativeSearchBuilderContract(ClassNode search) {
        return hasNativeSearchBuilderContract(search, "<init>", "(Lmezz/jei/gui/search/ElementPrefixParser;)V");
    }

    /** JEI builds whose collection constructor builds each storage (15.24-15.65, 19.42-19.59, 29.43). */
    static boolean hasNativeSearchCollectionBuilderContract(ClassNode search) {
        return hasNativeSearchBuilderContract(search, "<init>", DIRECT_SEARCH_CONSTRUCTOR);
    }

    /** JEI builds that build each storage in the static {@code createSearchable} helper (15.66+, 19.60+, 29.46+). */
    static boolean hasNativeSearchableBuilderContract(ClassNode search) {
        if (search == null || search.methods.stream().noneMatch(method -> method.name.equals("createSearchable")
            && method.desc.equals(SEARCHABLE_FACTORY_DESCRIPTOR) && (method.access & Opcodes.ACC_STATIC) != 0)) {
            return false;
        }
        return hasNativeSearchBuilderContract(search, "createSearchable", SEARCHABLE_FACTORY_DESCRIPTOR);
    }

    private static boolean hasNativeSearchBuilderContract(ClassNode search, String name, String descriptor) {
        if (search == null) { return false; }
        for (MethodNode method : search.methods) {
            // The packaged injector names this exact method. A build call in another
            // overload does not make that injection target available (GitHub issue #10).
            if (!method.name.equals(name)
                || !method.desc.equals(descriptor)) { continue; }
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode invocation
                    && invocation.owner.equals("mezz/jei/api/search/ISearchStorageBuilder")
                    && invocation.name.equals("build") && invocation.desc.equals("()Lmezz/jei/api/search/ISearchStorage;")) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean hasModernIngredientFilterConstructorContract(ClassNode filter) {
        return filter != null && Requirement.method("", "<init>",
            "(Lmezz/jei/gui/filter/IFilterTextSource;Lmezz/jei/common/config/IClientConfig;"
                + "Lmezz/jei/common/config/IIngredientFilterConfig;Lmezz/jei/api/runtime/IIngredientManager;"
                + "Ljava/util/Comparator;Ljava/util/List;Lmezz/jei/api/helpers/IModIdHelper;"
                + "Lmezz/jei/api/runtime/IIngredientVisibility;Lmezz/jei/api/helpers/IColorHelper;"
                + "Lmezz/jei/common/config/IClientToggleState;)V").isPresentIn(filter);
    }

    static final String DIRECT_SEARCH_FILTER_MIXIN = MIXIN_PACKAGE + "IngredientFilterDirectSearchMixin";
    static final String DIRECT_SEARCH_ACCESSOR = MIXIN_PACKAGE + "accessor.ElementSearchStorageAccessor";
    private static final String ELEMENT_SEARCH = "mezz/jei/gui/search/ElementSearch";
    static final String DIRECT_SEARCH_CONSTRUCTOR = "(Lmezz/jei/gui/search/ElementPrefixParser;"
        + "Ljava/util/Collection;Lmezz/jei/api/runtime/IIngredientManager;)V";
    private static final String DIRECT_FILTER_CONSTRUCTOR = "(Lmezz/jei/gui/filter/IFilterTextSource;"
        + "Lmezz/jei/common/config/IClientConfig;Lmezz/jei/common/config/IIngredientFilterConfig;"
        + "Lmezz/jei/api/runtime/IIngredientManager;Ljava/util/function/Function;Ljava/util/List;"
        + "Lmezz/jei/api/helpers/IModIdHelper;Lmezz/jei/api/runtime/IIngredientVisibility;"
        + "Lmezz/jei/gui/config/IngredientTypeSortingConfig;Lmezz/jei/api/helpers/IColorHelper;"
        + "Lmezz/jei/api/search/ISearchStorageBuilderFactory;Lmezz/jei/common/config/IClientToggleState;)V";

    // A deferred search applies visibility immediately before each add. Only suppress the
    // constructor pass if its return value is unused and the search was already constructed.
    static boolean hasDeferredVisibilityContract(ClassNode filter) {
        if (filter == null || !INGREDIENT_FILTER.equals(filter.name)) {
            return false;
        }
        int matching = 0;
        for (MethodNode method : filter.methods) {
            if (!method.name.equals("<init>") || (!DIRECT_FILTER_CONSTRUCTOR.equals(method.desc)
                && !FACTORY_FILTER_CONSTRUCTORS.contains(method.desc))) {
                continue;
            }
            boolean searchCreated = false;
            for (AbstractInsnNode instruction : method.instructions) {
                if (!(instruction instanceof MethodInsnNode call)) {
                    continue;
                }
                if ((ELEMENT_SEARCH.equals(call.owner) && "<init>".equals(call.name)
                    && DIRECT_SEARCH_CONSTRUCTOR.equals(call.desc))
                    || (INGREDIENT_FILTER.equals(call.owner) && "createElementSearch".equals(call.name)
                    && CREATE_ELEMENT_SEARCH_DESCRIPTOR.equals(call.desc))) {
                    searchCreated = true;
                }
                if (INGREDIENT_FILTER.equals(call.owner) && "updateHiddenState".equals(call.name)) {
                    AbstractInsnNode next = call.getNext();
                    while (next != null && next.getOpcode() < 0) {
                        next = next.getNext();
                    }
                    if (!searchCreated || !"(Lmezz/jei/gui/ingredients/IListElement;)Z".equals(call.desc)
                        || next == null || next.getOpcode() != Opcodes.POP) {
                        return false;
                    }
                    matching++;
                }
            }
        }
        return matching == 1;
    }

    /**
     * JEI 15.73+, 19.68+ and 29.51+ construct {@code ElementSearch} inside the filter constructor instead of
     * calling {@code createElementSearch}. The wrapped instantiation must be the only one in the verified
     * constructor, and every member the mixin shadows or invokes must exist.
     */
    static boolean hasDirectSearchFilterContract(ClassNode filter) {
        if (filter == null
            || !Requirement.method("", "notifyListenersOfChange", "()V").isPresentIn(filter)
            || !Requirement.method("", "rebuildItemFilter", "()V").isPresentIn(filter)
            || !Requirement.method("", "invalidateCache", "()V").isPresentIn(filter)
            || !Requirement.method("", "updateHiddenState", "(Lmezz/jei/gui/ingredients/IListElement;)Z").isPresentIn(filter)
            || !Requirement.field("", "elementSearch", "Lmezz/jei/gui/search/IElementSearch;").isPresentIn(filter)) {
            return false;
        }
        for (MethodNode method : filter.methods) {
            if (!method.name.equals("<init>") || !method.desc.equals(DIRECT_FILTER_CONSTRUCTOR)) {
                continue;
            }
            int instantiations = 0;
            int constructions = 0;
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof TypeInsnNode type && type.getOpcode() == Opcodes.NEW
                    && type.desc.equals(ELEMENT_SEARCH)) {
                    instantiations++;
                } else if (instruction instanceof MethodInsnNode invocation) {
                    if (invocation.owner.equals("mezz/jei/gui/ingredients/IngredientFilter")
                        && invocation.name.equals("createElementSearch")) {
                        return false;
                    }
                    if (invocation.owner.equals(ELEMENT_SEARCH) && invocation.name.equals("<init>")) {
                        if (!invocation.desc.equals(DIRECT_SEARCH_CONSTRUCTOR)) {
                            return false;
                        }
                        constructions++;
                    }
                }
            }
            return instantiations == 1 && constructions == 1;
        }
        return false;
    }

    /**
     * The search is built empty and filled with {@code add}; its storages are read from the searchables map
     * for flushing, and the failure fallback constructs a full search with the same constructor.
     */
    static boolean hasDirectSearchStorageContract(ClassNode search, ClassNode searchable) {
        return search != null && searchable != null
            && Requirement.method("", "<init>", DIRECT_SEARCH_CONSTRUCTOR).isPresentIn(search)
            && Requirement.method("", "add",
                "(Lmezz/jei/gui/ingredients/IListElementInfo;Lmezz/jei/api/runtime/IIngredientManager;)V").isPresentIn(search)
            && Requirement.field("", "prefixedSearchables", "Ljava/util/Map;").isPresentIn(search)
            && Requirement.method("", "getSearchStorage", "()Lmezz/jei/api/search/ISearchStorage;").isPresentIn(searchable);
    }

    static final String FACTORY_FILTER_MIXIN = MIXIN_PACKAGE + "IngredientFilterFactoryMixin";
    static final String INCREMENTAL_FILTER_MIXIN = MIXIN_PACKAGE + "IngredientFilterIncrementalMixin";
    static final String NATIVE_COLLECTION_BUILDER_MIXIN = MIXIN_PACKAGE + "JeiNativeSearchCollectionBuilderMixin";
    static final String NATIVE_SEARCHABLE_BUILDER_MIXIN = MIXIN_PACKAGE + "JeiNativeSearchableBuilderMixin";
    private static final String INGREDIENT_FILTER = "mezz/jei/gui/ingredients/IngredientFilter";
    static final String SEARCHABLE_FACTORY_DESCRIPTOR = "(Lmezz/jei/common/search/PrefixInfo;Ljava/util/Collection;)"
        + "Lmezz/jei/common/search/PrefixedSearchable;";
    private static final String CREATE_ELEMENT_SEARCH_DESCRIPTOR = "(Lmezz/jei/common/config/IClientConfig;"
        + "Lmezz/jei/gui/search/ElementPrefixParser;Ljava/util/List;Lmezz/jei/api/runtime/IIngredientManager;)"
        + "Lmezz/jei/gui/search/IElementSearch;";
    private static final String CREATE_EMPTY_ELEMENT_SEARCH_DESCRIPTOR = "(Lmezz/jei/common/config/IClientConfig;"
        + "Lmezz/jei/gui/search/ElementPrefixParser;)Lmezz/jei/gui/search/IElementSearch;";
    private static final String ADD_INGREDIENT_DESCRIPTOR = "(Lmezz/jei/gui/ingredients/IListElementInfo;)V";
    /** JEI 15.24-15.25, then 15.26-15.59 and 19.42-19.54, then 15.60-15.72, 19.55-19.67 and 29.38-29.50. */
    static final Set<String> FACTORY_FILTER_CONSTRUCTORS = Set.of(
        "(Lmezz/jei/gui/filter/IFilterTextSource;Lmezz/jei/common/config/IClientConfig;"
            + "Lmezz/jei/common/config/IIngredientFilterConfig;Lmezz/jei/api/runtime/IIngredientManager;"
            + "Ljava/util/Comparator;Ljava/util/List;Lmezz/jei/api/helpers/IModIdHelper;"
            + "Lmezz/jei/api/runtime/IIngredientVisibility;Lmezz/jei/api/helpers/IColorHelper;"
            + "Lmezz/jei/api/search/ISearchStorageBuilderFactory;Lmezz/jei/common/config/IClientToggleState;)V",
        "(Lmezz/jei/gui/filter/IFilterTextSource;Lmezz/jei/common/config/IClientConfig;"
            + "Lmezz/jei/common/config/IIngredientFilterConfig;Lmezz/jei/api/runtime/IIngredientManager;"
            + "Ljava/util/function/Function;Ljava/util/List;Lmezz/jei/api/helpers/IModIdHelper;"
            + "Lmezz/jei/api/runtime/IIngredientVisibility;Lmezz/jei/api/helpers/IColorHelper;"
            + "Lmezz/jei/api/search/ISearchStorageBuilderFactory;Lmezz/jei/common/config/IClientToggleState;)V",
        DIRECT_FILTER_CONSTRUCTOR);
    /** JEI 19.37, then 19.38-19.39. */
    static final Set<String> INCREMENTAL_FILTER_CONSTRUCTORS = Set.of(
        "(Lmezz/jei/gui/filter/IFilterTextSource;Lmezz/jei/common/config/IClientConfig;"
            + "Lmezz/jei/common/config/IIngredientFilterConfig;Lmezz/jei/api/runtime/IIngredientManager;"
            + "Ljava/util/Comparator;Ljava/util/List;Lmezz/jei/api/helpers/IModIdHelper;"
            + "Lmezz/jei/api/runtime/IIngredientVisibility;Lmezz/jei/api/helpers/IColorHelper;"
            + "Lmezz/jei/api/search/ISearchStorageFactory;Lmezz/jei/common/config/IClientToggleState;)V",
        "(Lmezz/jei/gui/filter/IFilterTextSource;Lmezz/jei/common/config/IClientConfig;"
            + "Lmezz/jei/common/config/IIngredientFilterConfig;Lmezz/jei/api/runtime/IIngredientManager;"
            + "Ljava/util/function/Function;Ljava/util/List;Lmezz/jei/api/helpers/IModIdHelper;"
            + "Lmezz/jei/api/runtime/IIngredientVisibility;Lmezz/jei/api/helpers/IColorHelper;"
            + "Lmezz/jei/api/search/ISearchStorageFactory;Lmezz/jei/common/config/IClientToggleState;)V");

    /**
     * JEI builds whose filter constructor builds the search in the private four-argument
     * {@code createElementSearch} factory. The redirected call must be the only factory call in the one
     * verified constructor, and every member the mixin shadows or invokes must exist.
     */
    static boolean hasIngredientFilterFactoryContract(ClassNode filter) {
        if (!hasBudgetedFilterMembers(filter) || !hasStaticMethod(filter, "createElementSearch", CREATE_ELEMENT_SEARCH_DESCRIPTOR)) {
            return false;
        }
        int constructors = 0;
        for (MethodNode method : filter.methods) {
            if (!method.name.equals("<init>")) {
                continue;
            }
            if (INCREMENTAL_FILTER_CONSTRUCTORS.contains(method.desc)) {
                return false;
            }
            if (!FACTORY_FILTER_CONSTRUCTORS.contains(method.desc)) {
                continue;
            }
            constructors++;
            int factoryCalls = 0;
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode invocation && invocation.owner.equals(INGREDIENT_FILTER)
                    && invocation.name.equals("createElementSearch")) {
                    if (!invocation.desc.equals(CREATE_ELEMENT_SEARCH_DESCRIPTOR)) {
                        return false;
                    }
                    factoryCalls++;
                }
            }
            if (factoryCalls != 1) {
                return false;
            }
        }
        return constructors == 1;
    }

    /**
     * JEI 19.37-19.39 create an empty search and call {@code addIngredient} once per ingredient from an
     * eleven-argument constructor. The redirected add must be the only one in that constructor.
     */
    static boolean hasIngredientFilterIncrementalContract(ClassNode filter) {
        if (!hasBudgetedFilterMembers(filter)
            || !hasStaticMethod(filter, "createElementSearch", CREATE_EMPTY_ELEMENT_SEARCH_DESCRIPTOR)
            || !Requirement.method("", "addIngredient", ADD_INGREDIENT_DESCRIPTOR).isPresentIn(filter)
            || !Requirement.field("", "ingredientManager", "Lmezz/jei/api/runtime/IIngredientManager;").isPresentIn(filter)) {
            return false;
        }
        int constructors = 0;
        for (MethodNode method : filter.methods) {
            if (!method.name.equals("<init>")) {
                continue;
            }
            if (FACTORY_FILTER_CONSTRUCTORS.contains(method.desc)) {
                return false;
            }
            if (!INCREMENTAL_FILTER_CONSTRUCTORS.contains(method.desc)) {
                continue;
            }
            constructors++;
            int adds = 0;
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode invocation && invocation.owner.equals(INGREDIENT_FILTER)) {
                    if (invocation.name.equals("createElementSearch")
                        && !invocation.desc.equals(CREATE_EMPTY_ELEMENT_SEARCH_DESCRIPTOR)) {
                        return false;
                    }
                    if (invocation.name.equals("addIngredient")) {
                        if (!invocation.desc.equals(ADD_INGREDIENT_DESCRIPTOR) || invocation.getOpcode() != Opcodes.INVOKEVIRTUAL) {
                            return false;
                        }
                        adds++;
                    }
                }
            }
            if (adds != 1) {
                return false;
            }
        }
        return constructors == 1;
    }

    private static boolean hasBudgetedFilterMembers(ClassNode filter) {
        return filter != null
            && Requirement.method("", "notifyListenersOfChange", "()V").isPresentIn(filter)
            && Requirement.method("", "rebuildItemFilter", "()V").isPresentIn(filter)
            && Requirement.method("", "invalidateCache", "()V").isPresentIn(filter)
            && Requirement.method("", "updateHiddenState", "(Lmezz/jei/gui/ingredients/IListElement;)Z").isPresentIn(filter)
            && Requirement.field("", "elementSearch", "Lmezz/jei/gui/search/IElementSearch;").isPresentIn(filter)
            && Requirement.field("", "elementPrefixParser", "Lmezz/jei/gui/search/ElementPrefixParser;").isPresentIn(filter)
            && Requirement.field("", "clientConfig", "Lmezz/jei/common/config/IClientConfig;").isPresentIn(filter);
    }

    private static boolean hasStaticMethod(ClassNode owner, String name, String descriptor) {
        return owner.methods.stream().anyMatch(method -> method.name.equals(name) && method.desc.equals(descriptor)
            && (method.access & Opcodes.ACC_STATIC) != 0);
    }

    static boolean hasTooltipSettingsContract(ClassNode config) {
        return config != null && (Requirement.method("", "getSearchAdvancedTooltips", "()Z").isPresentIn(config)
            || Requirement.method("", "searchAdvancedTooltips", "()Lnet/mezzdev/config/api/value/IConfigValue;").isPresentIn(config));
    }

    static boolean hasTooltipLowMemoryContract(ClassNode config) {
        return config != null && (Requirement.method("", "isLowMemorySlowSearchEnabled", "()Z").isPresentIn(config)
            || Requirement.method("", "lowMemorySlowSearchEnabled", "()Lnet/mezzdev/config/api/value/IConfigValue;").isPresentIn(config)
            // JEI 19.38-19.54 kept its own config value type before moving to MezzConfig.
            || Requirement.method("", "lowMemorySlowSearchEnabled", "()Lmezz/jei/api/runtime/config/IJeiConfigValue;").isPresentIn(config));
    }

    static char detectTooltipPrefix(ClassNode parser) {
        char found = 0;
        for (MethodNode method : parser.methods) {
            if (!method.name.equals("<init>")) {
                continue;
            }
            int candidate = -1;
            boolean tooltipConfigValue = false;
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof IntInsnNode integer && integer.getOpcode() == Opcodes.BIPUSH) {
                    candidate = integer.operand;
                    tooltipConfigValue = false;
                } else if (instruction instanceof InvokeDynamicInsnNode dynamic) {
                    for (Object argument : dynamic.bsmArgs) {
                        if (argument instanceof Handle handle
                            && ((handle.getOwner().equals("mezz/jei/common/config/IIngredientFilterConfig")
                                && handle.getName().equals("getTooltipSearchMode"))
                                || (tooltipConfigValue && dynamic.name.equals("getMode")
                                    && dynamic.desc.equals("(Lnet/mezzdev/config/api/value/IConfigValue;)Lmezz/jei/common/search/PrefixInfo$IModeGetter;")
                                    && handle.getOwner().equals("net/mezzdev/config/api/value/IConfigValue")
                                    && handle.getName().equals("get") && handle.getDesc().equals("()Ljava/lang/Object;")))) {
                            if (found != 0 || candidate < 33 || candidate > 126) {
                                return 0;
                            }
                            found = (char) candidate;
                        }
                    }
                    tooltipConfigValue = false;
                } else if (instruction instanceof MethodInsnNode invocation) {
                    if (invocation.owner.equals("mezz/jei/common/config/IIngredientFilterConfig")) {
                        tooltipConfigValue = invocation.name.equals("tooltipSearchMode")
                            && invocation.desc.equals("()Lnet/mezzdev/config/api/value/IConfigValue;");
                    }
                    if (invocation.name.equals("addPrefix")) {
                        candidate = -1;
                        tooltipConfigValue = false;
                    }
                }
            }
        }
        return found;
    }

    static boolean hasTooltipReloadContract(ClassNode reload) {
        String descriptor = "(Lnet/minecraft/server/packs/resources/ResourceManager;)V";
        return reload != null && (Requirement.method("", "onResourceManagerReload", descriptor).isPresentIn(reload)
            || Requirement.method("", "m_6213_", descriptor).isPresentIn(reload));
    }
}

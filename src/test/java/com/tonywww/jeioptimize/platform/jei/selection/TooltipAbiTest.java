package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

public final class TooltipAbiTest {
    public static void main(String[] arguments) throws IOException {
        verifySelectionCleanup();
        check(com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState.foreignStartupId("JEAsync")
            && com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState.foreignStartupId("jei_async")
            && !com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState.foreignStartupId("jei"),
            "async lifecycle ownership");
        verifyEarlyConfigMigration();
        TooltipStartupAbiTest.verify();
        var flags = EarlyMixinConfig.parse(java.util.List.of(
            "\uFEFF[other]", "enabled=false", "[general] # section", "enabled = true # comment",
            "[async]", "enabled=false", "tooltipSearchIndex = false", "parallelVanillaRecipes = unknown",
            "[diagnostics]", "tooltipSearchIndex=true", "tooltipSearchMetrics = true"));
        check(Boolean.TRUE.equals(flags.get("general.enabled"))
            && Boolean.FALSE.equals(flags.get("async.tooltipSearchIndex"))
            && Boolean.TRUE.equals(flags.get("diagnostics.tooltipSearchMetrics"))
            && !flags.containsKey("async.parallelVanillaRecipes"), "early flags honor section and default");
        TooltipRecipeCatalystAbiTest.verify();
        TooltipReturnCallbackAbiTest.verify();
        verifyRecipeIndexGetters();
        verifyFrameLimiterHook();
        verifyPluginCallbackRoutingContract();
        verifyLegacyGridRefreshContract();
        verifyRecipeBookmarkIconContract();
        verifyStorageInMotionSubtypeClassification();
        verifyRenderPreparationGuard();
        verifyNativeSearchBuilderContract();
        verifyModernIngredientFilterConstructorContract();
        verifyDirectSearchContracts();
        verifyBudgetedFilterVariantContracts();
        verifyMineColoniesContracts();
        verifyAliManagedWait();
        verifyMineColoniesAttributeContract();
        verifyIronsSpellsContracts();
        check(!JeiOptMixinPlugin.hasCompatibilityContract("compat.tconstruct.TinkersJeiPluginMixin", name -> {
            check(name.startsWith("slimeknights.tconstruct."), "absent Tinkers must skip shared JEI and Forge checks");
            return null;
        }), "missing Tinkers is optional");
        check(!JeiOptMixinPlugin.hasCompatibilityContract("compat.thermal.ThermalExpansionJeiPluginMixin", name -> {
            check(name.startsWith("cofh.thermal.expansion."), "Thermal Core alone cannot enable Expansion checks");
            return null;
        }), "missing Thermal Expansion is optional");
        ClassNode grid = new ClassNode();
        check(!JeiOptMixinPlugin.hasStartupGridRefreshContract(grid), "missing grid listener");
        MethodNode listener = new MethodNode(Opcodes.ACC_PRIVATE, "lambda$new$0", "()V", null, null);
        grid.methods.add(listener);
        String gridOwner = "mezz/jei/gui/overlay/ingredients/IngredientGridWithNavigation";
        listener.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, gridOwner, "getPageAnchorElement",
            "()Lmezz/jei/gui/overlay/elements/IElement;", false));
        check(!JeiOptMixinPlugin.hasStartupGridRefreshContract(grid), "unrelated lambda rejected");
        listener.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, gridOwner, "updateLayoutKeepingPageAnchorVisible",
            "(Lmezz/jei/gui/overlay/elements/IElement;)V", false));
        check(JeiOptMixinPlugin.hasStartupGridRefreshContract(grid), "verified grid-only listener");
        ClassNode reload = new ClassNode();
        check(!FilterMixinContracts.hasTooltipReloadContract(reload), "missing reload hook");
        reload.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "m_6213_",
            "(Lnet/minecraft/server/packs/resources/ResourceManager;)V", null, null));
        check(FilterMixinContracts.hasTooltipReloadContract(reload), "production Forge reload hook");
        reload.methods.get(0).name = "onResourceManagerReload";
        check(FilterMixinContracts.hasTooltipReloadContract(reload), "named reload hook");
        reload.methods.get(0).desc = "()V";
        check(!FilterMixinContracts.hasTooltipReloadContract(reload), "reject changed reload descriptor");
        check(FilterMixinContracts.detectTooltipPrefix(new ClassNode()) == 0, "missing constructor");
        ClassNode parser = fixture('#', "getTagSearchMode");
        check(FilterMixinContracts.detectTooltipPrefix(parser) == 0, "tag is not tooltip");
        parser = fixture('#', "getTooltipSearchMode");
        check(FilterMixinContracts.detectTooltipPrefix(parser) == '#', "legacy prefix");
        parser = fixture('$', "getTooltipSearchMode");
        check(FilterMixinContracts.detectTooltipPrefix(parser) == '$', "modern prefix");
        parser.methods.add(fixture('#', "getTooltipSearchMode").methods.get(0));
        check(FilterMixinContracts.detectTooltipPrefix(parser) == 0, "ambiguous prefix");
        parser = fixture(0, "getTooltipSearchMode");
        check(FilterMixinContracts.detectTooltipPrefix(parser) == 0, "invalid prefix");
        parser = fixture('#', "getTooltipSearchMode");
        parser.methods.get(0).instructions.insertBefore(parser.methods.get(0).instructions.getLast(),
            new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "Parser", "addPrefix", "()V", false));
        check(FilterMixinContracts.detectTooltipPrefix(parser) == 0, "do not reuse prior prefix");
        ClassNode config = new ClassNode();
        check(!FilterMixinContracts.hasTooltipSettingsContract(config), "missing advanced setting");
        config.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "searchAdvancedTooltips",
            "()Lnet/mezzdev/config/api/value/IConfigValue;", null, null));
        check(FilterMixinContracts.hasTooltipSettingsContract(config), "MezzConfig setting");
        check(!FilterMixinContracts.hasTooltipLowMemoryContract(config), "advanced is not low-memory");
        config.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "lowMemorySlowSearchEnabled",
            "()Lnet/mezzdev/config/api/value/IConfigValue;", null, null));
        check(FilterMixinContracts.hasTooltipLowMemoryContract(config), "MezzConfig low-memory protection");
        ClassNode jeiValueConfig = new ClassNode();
        jeiValueConfig.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "lowMemorySlowSearchEnabled",
            "()Lmezz/jei/api/runtime/config/IJeiConfigValue;", null, null));
        check(FilterMixinContracts.hasTooltipLowMemoryContract(jeiValueConfig), "JEI config-value low-memory protection");
        jeiValueConfig.methods.get(0).desc = "()Ljava/lang/Object;";
        check(!FilterMixinContracts.hasTooltipLowMemoryContract(jeiValueConfig), "unknown low-memory value type rejected");
        parser = configValueFixture("tooltipSearchMode");
        check(FilterMixinContracts.detectTooltipPrefix(parser) == '$', "MezzConfig tooltip prefix");
        check(FilterMixinContracts.detectTooltipPrefix(configValueFixture("tagSearchMode")) == 0, "config value is not enough");
        parser.methods.add(configValueFixture("tooltipSearchMode").methods.get(0));
        check(FilterMixinContracts.detectTooltipPrefix(parser) == 0, "ambiguous MezzConfig prefix");

        for (String argument : arguments) {
            if (verifyCompatibilityArchive(argument)) {
                continue;
            }
            try (ZipFile archive = new ZipFile(argument)) {
                TooltipRecipeCatalystAbiTest.verifyArchive(archive);
                if (argument.endsWith("jei-1.21.1-neoforge-19.76.1.484.jar")) {
                    String collect = "mezz/jei/library/recipes/collect/";
                    String variant = RecipeIndexContract.select(
                        readOptionalClass(archive, collect + "IngredientToRecipesMap.class"),
                        readOptionalClass(archive, collect + "IngredientUidIndex.class"));
                    check("Exact".equals(variant), "JEI 19.76.1.484 must select the two-argument recipe getter");
                }
                verifyRepresentativeRecipeContracts(archive, argument);
                verifyLegacyLayoutTicks(archive, argument);
                TooltipReturnCallbackAbiTest.verifyArchive(archive);
                var callerEntry = archive.getEntry("mezz/jei/library/load/PluginCaller.class");
                if (callerEntry != null) {
                    try (InputStream source = archive.getInputStream(callerEntry)) {
                        ClassNode caller = new ClassNode();
                        new ClassReader(source).accept(caller, 0);
                        TooltipStartupAbiTest.verifyArchive(
                            readOptionalClass(archive, "mezz/jei/library/startup/JeiStarter.class"), caller, argument);
                        if (argument.endsWith("15.74.0.228.jar") || argument.endsWith("15.20.0.116.jar")
                            || argument.endsWith("29.43.0.106.jar") || argument.endsWith("19.76.1.484.jar")) {
                            verifyStructuralHooks(archive, argument);
                            verifyRecipeCollection(archive, argument);
                            var loader = readOptionalClass(archive, "mezz/jei/library/load/PluginLoader.class");
                            var api = readOptionalClass(archive, "mezz/jei/api/IModPlugin.class");
                            var starter = readOptionalClass(archive, "mezz/jei/library/startup/JeiStarter.class");
                            check(PluginStageContract.categories(loader, caller), "verified category dispatch " + argument);
                            var empty = PluginStageContract.emptyStages(api, loader, starter);
                            check(empty.containsKey("Registering item subtypes") && empty.containsKey("Registering fluid subtypes"),
                                "verified subtype dispatch " + argument);
                            if (argument.endsWith("15.74.0.228.jar")) {
                                check(empty.containsKey("Configuring JEI"), "ALI config callback");
                            }
                            var method = api.methods.stream().filter(m -> m.name.equals("registerItemSubtypes")).findFirst().orElseThrow();
                            method.instructions.insert(new org.objectweb.asm.tree.InsnNode(Opcodes.NOP));
                            check(!PluginStageContract.emptyStages(api, loader, starter).containsKey("Registering item subtypes"),
                                "modified default callback rejected");
                        }
                        check(JeiOptMixinPlugin.hasPluginCallbackRoutingContract(caller),
                            "released callback argument routing " + argument);
                        check(JeiOptMixinPlugin.hasPluginTimerEndContract(caller),
                            "released plugin timer boundary " + argument);
                    }
                }
                var searchEntry = archive.getEntry("mezz/jei/gui/search/ElementSearch.class");
                if (searchEntry != null) {
                    try (InputStream source = archive.getInputStream(searchEntry)) {
                        ClassNode search = new ClassNode();
                        new ClassReader(source).accept(search, 0);
                        boolean supported = FilterMixinContracts.hasNativeSearchBuilderContract(search);
                        boolean collectionBuilder = FilterMixinContracts.hasNativeSearchCollectionBuilderContract(search);
                        boolean searchableBuilder = FilterMixinContracts.hasNativeSearchableBuilderContract(search);
                        check(!(collectionBuilder && searchableBuilder) && !(supported && collectionBuilder),
                            "one native builder variant per ElementSearch " + argument);
                        String variant = filterVariant(argument);
                        if ("factory".equals(variant)) {
                            check(!supported && (collectionBuilder || searchableBuilder),
                                "factory-built JEI defers its bulk builders " + argument);
                        }
                        if (argument.contains("15.59.") || argument.contains("15.62.") || argument.contains("19.57.")
                            || argument.contains("29.43.")) {
                            check(collectionBuilder, "constructor-built storages " + argument);
                            var ctor = search.methods.stream().filter(method -> method.name.equals("<init>")).findFirst().orElseThrow();
                            String original = ctor.desc;
                            ctor.desc = "()V";
                            check(!FilterMixinContracts.hasNativeSearchCollectionBuilderContract(search), "changed builder constructor rejected");
                            ctor.desc = original;
                        }
                        if (argument.contains("15.70.") || argument.contains("15.71.") || argument.contains("19.64.")
                            || argument.contains("29.46.") || argument.contains("29.47.")) {
                            check(searchableBuilder && !collectionBuilder, "createSearchable-built storages " + argument);
                            var helper = search.methods.stream().filter(method -> method.name.equals("createSearchable")).findFirst().orElseThrow();
                            helper.access &= ~Opcodes.ACC_STATIC;
                            check(!FilterMixinContracts.hasNativeSearchableBuilderContract(search), "instance createSearchable rejected");
                            helper.access |= Opcodes.ACC_STATIC;
                        }
                        boolean hasTargetConstructor = search.methods.stream().anyMatch(method -> method.name.equals("<init>")
                            && method.desc.equals("(Lmezz/jei/gui/search/ElementPrefixParser;)V"));
                        check(!supported || hasTargetConstructor, "released native builder requires its injection constructor");
                        if (argument.contains("19.56.") || argument.contains("19.57.")) {
                            check(!supported, "changed ElementSearch constructor disables native builder " + argument);
                        }
                        System.out.println("Native builder ABI: " + Path.of(argument).getFileName() + " supported=" + supported
                            + " collection=" + collectionBuilder + " createSearchable=" + searchableBuilder);
                    }
                }
                try (InputStream source = archive.getInputStream(archive.getEntry("mezz/jei/common/Internal.class"))) {
                    ClassNode internal = new ClassNode();
                    new ClassReader(source).accept(internal, 0);
                    check(JeiOptMixinPlugin.hasRuntimeAccessContract(internal), "released nullable runtime field " + argument);
                }
                var bookmarkEntry = archive.getEntry("mezz/jei/gui/overlay/elements/RecipeBookmarkElement.class");
                check(bookmarkEntry != null, "released recipe bookmark element " + argument);
                try (InputStream source = archive.getInputStream(bookmarkEntry)) {
                    ClassNode element = new ClassNode();
                    new ClassReader(source).accept(element, 0);
                    boolean supported = JeiOptMixinPlugin.hasRecipeBookmarkIconContract(element);
                    check(supported, "released recipe bookmark icon contract " + argument);
                    System.out.println("Recipe bookmark icon ABI: " + Path.of(argument).getFileName() + " supported=" + supported);
                }
                boolean verifiedFilterConstructor;
                try (InputStream source = archive.getInputStream(archive.getEntry("mezz/jei/gui/ingredients/IngredientFilter.class"))) {
                    ClassNode filter = new ClassNode();
                    new ClassReader(source).accept(filter, 0);
                    boolean supported = FilterMixinContracts.hasModernIngredientFilterConstructorContract(filter);
                    boolean factoryFilter = FilterMixinContracts.hasIngredientFilterFactoryContract(filter);
                    boolean incrementalFilter = FilterMixinContracts.hasIngredientFilterIncrementalContract(filter);
                    verifiedFilterConstructor = supported || factoryFilter || incrementalFilter;
                    String variant = filterVariant(argument);
                    verifySearchWrites(archive, filter, variant, argument);
                    if (variant != null) {
                        check(factoryFilter == variant.equals("factory"), "factory filter variant " + argument);
                        check(incrementalFilter == variant.equals("incremental"), "incremental filter variant " + argument);
                    }
                    if (factoryFilter || incrementalFilter) {
                        check(!supported, "released budgeted filter variants are exclusive " + argument);
                        var field = filter.fields.stream().filter(candidate -> candidate.name.equals("elementSearch")).findFirst().orElseThrow();
                        String original = field.desc;
                        field.desc = "Ljava/lang/Object;";
                        check(!FilterMixinContracts.hasIngredientFilterFactoryContract(filter)
                            && !FilterMixinContracts.hasIngredientFilterIncrementalContract(filter), "changed shadow field rejected " + argument);
                        field.desc = original;
                    }
                    if (argument.contains("19.56.") || argument.contains("19.57.")) {
                        check(!supported, "changed ingredient filter constructor retains native construction " + argument);
                    }
                    System.out.println("Ingredient filter constructor ABI: " + Path.of(argument).getFileName() + " supported=" + supported
                        + " factory=" + factoryFilter + " incremental=" + incrementalFilter);
                    boolean directFilter = FilterMixinContracts.hasDirectSearchFilterContract(filter);
                    if (argument.contains("15.74.0.228") || argument.contains("19.70.0.468") || argument.contains("29.43.0.107")) {
                        check(FilterMixinContracts.hasDeferredVisibilityContract(filter), "discarded constructor visibility " + argument);
                    }
                    check(!directFilter || (!supported && !factoryFilter && !incrementalFilter),
                        "direct ElementSearch filter variant is exclusive " + argument);
                    var directSearchEntry = archive.getEntry("mezz/jei/gui/search/ElementSearch.class");
                    var searchableEntry = archive.getEntry("mezz/jei/common/search/PrefixedSearchable.class");
                    boolean directSearch = false;
                    if (directSearchEntry != null && searchableEntry != null) {
                        ClassNode search = new ClassNode();
                        ClassNode searchable = new ClassNode();
                        try (InputStream searchSource = archive.getInputStream(directSearchEntry);
                             InputStream searchableSource = archive.getInputStream(searchableEntry)) {
                            new ClassReader(searchSource).accept(search, 0);
                            new ClassReader(searchableSource).accept(searchable, 0);
                        }
                        directSearch = directFilter && FilterMixinContracts.hasDirectSearchStorageContract(search, searchable);
                    }
                    if ("direct".equals(variant)) {
                        check(directSearch, "Lucene-based JEI enables the direct ElementSearch budgeted filter " + argument);
                    }
                    if (argument.contains("15.20.") || argument.contains("15.21.") || argument.contains("15.62.")
                        || argument.contains("19.27.") || argument.contains("19.57.") || argument.contains("19.64.")
                        || argument.contains("29.43.")) {
                        check(!directFilter, "factory-based JEI builds keep their own filter variant " + argument);
                    }
                    System.out.println("Direct search filter ABI: " + Path.of(argument).getFileName() + " supported=" + directSearch);
                }
                if (argument.contains("15.59.") || argument.contains("19.56.")) {
                    try (InputStream source = archive.getInputStream(archive.getEntry("mezz/jei/gui/events/GuiEventHandler.class"))) {
                        ClassNode handler = new ClassNode();
                        new ClassReader(source).accept(handler, 0);
                        check(handler.methods.stream().anyMatch(method -> method.name.equals("updateForScreenRender")
                            && method.desc.equals("(Lnet/minecraft/client/gui/screens/Screen;II)V")), "released render preparation entry point");
                    }
                }
                var gridEntry = archive.getEntry("mezz/jei/gui/overlay/ingredients/IngredientGridWithNavigation.class");
                if (gridEntry == null) {
                    gridEntry = archive.getEntry("mezz/jei/gui/overlay/IngredientGridWithNavigation.class");
                }
                if (gridEntry != null) {
                    try (InputStream source = archive.getInputStream(gridEntry)) {
                        ClassNode realGrid = new ClassNode();
                        new ClassReader(source).accept(realGrid, 0);
                        boolean supported = JeiOptMixinPlugin.hasStartupGridRefreshContract(realGrid);
                        boolean legacySupported = JeiOptMixinPlugin.hasLegacyStartupGridRefreshContract(realGrid);
                        if (isEarlyForgeSearch(argument)) {
                            check(!legacySupported && !supported, "skip early listener without isActive " + argument);
                        } else if (argument.contains("15.20.") || argument.contains("19.27.")) {
                            check(legacySupported && !supported, "legacy listener batching matches its own ABI " + argument);
                        }
                        if (argument.contains("15.59.0.212")) {
                            check(supported, "ATM9 grid refresh contract");
                        }
                        System.out.println("Grid refresh ABI: " + Path.of(argument).getFileName()
                            + " supported=" + supported + " legacySupported=" + legacySupported);
                    }
                }
                try (InputStream source = archive.getInputStream(archive.getEntry("mezz/jei/common/config/IClientConfig.class"))) {
                    ClassNode realClientConfig = new ClassNode();
                    new ClassReader(source).accept(realClientConfig, 0);
                    if (!FilterMixinContracts.hasTooltipLowMemoryContract(realClientConfig)) {
                        // JEI 15.74 removed this setting along with the verified filter ABI.
                        // Keep testing that fallback instead of requiring every release to expose it.
                        check(!verifiedFilterConstructor, "missing low-memory setting retains native filter construction");
                        System.out.println("Native filter fallback verified: " + Path.of(argument).getFileName());
                    }
                }
                try (InputStream source = archive.getInputStream(archive.getEntry("mezz/jei/common/config/IIngredientFilterConfig.class"))) {
                    ClassNode realConfig = new ClassNode();
                    new ClassReader(source).accept(realConfig, 0);
                    if (!FilterMixinContracts.hasTooltipSettingsContract(realConfig)) {
                        // JEI 19.38-19.54 expose this setting through their own config value type, which the
                        // tooltip index does not read; the budgeted filter does not need it.
                        check(realConfig.methods.stream().anyMatch(method -> method.name.equals("searchAdvancedTooltips")
                            && method.desc.equals("()Lmezz/jei/api/runtime/config/IJeiConfigValue;")),
                            "released advanced setting " + Path.of(argument).getFileName());
                        System.out.println("Tooltip settings bypass verified: " + Path.of(argument).getFileName());
                    }
                }
                try (InputStream source = archive.getInputStream(archive.getEntry("mezz/jei/gui/search/ElementPrefixParser.class"))) {
                    ClassNode realParser = new ClassNode();
                    new ClassReader(source).accept(realParser, 0);
                    // JEI 1.20.1 moved tooltip search from '#' to '$' in 15.48.
                    var release = java.util.regex.Pattern.compile("jei-1\\.20\\.1-[a-z]+-15\\.(\\d+)\\.")
                        .matcher(Path.of(argument).getFileName().toString());
                    char expected = release.find() && Integer.parseInt(release.group(1)) < 48 ? '#' : '$';
                    char prefix = FilterMixinContracts.detectTooltipPrefix(realParser);
                    if (prefix == 0) {
                        // Only the tooltip index needs the prefix; a release whose filter shape is verified
                        // keeps the budgeted native build without it.
                        check(!verifiedFilterConstructor || filterVariant(argument) != null,
                            "unrecognized parser retains native filter construction");
                        System.out.println("Tooltip capture bypass verified: " + Path.of(argument).getFileName());
                    } else {
                        check(prefix == expected, "released parser " + Path.of(argument).getFileName());
                        System.out.println("Tooltip ABI verified: " + Path.of(argument).getFileName() + " prefix=" + expected);
                    }
                }
                try (InputStream source = archive.getInputStream(archive.getEntry("mezz/jei/gui/startup/ResourceReloadHandler.class"))) {
                    ClassNode realReload = new ClassNode();
                    new ClassReader(source).accept(realReload, 0);
                    check(FilterMixinContracts.hasTooltipReloadContract(realReload), "released reload " + Path.of(argument).getFileName());
                }
            }
        }
        System.out.println("TooltipAbiTest passed");
    }

    private static boolean isEarlyForgeSearch(String argument) {
        String archive = Path.of(argument).getFileName().toString();
        return archive.contains("15.20.0.105") || archive.contains("15.20.0.111");
    }

    private static void verifyEarlyConfigMigration() throws IOException {
        Path dir = Files.createTempDirectory("jet-early-config-");
        Path current = dir.resolve("justenoughthreads-client.toml");
        Path legacy = dir.resolve("jei_optimize-client.toml");
        try {
            check(EarlyMixinConfig.load(dir).isEmpty(), "absent config leaves defaults");
            Files.writeString(legacy, "\uFEFF[general]\nenabled=false\n[syncOptimizations]\nbatchGtceuRecipeRegistration=false\n");
            var flags = EarlyMixinConfig.load(dir);
            check(Boolean.FALSE.equals(flags.get("general.enabled"))
                && Boolean.FALSE.equals(flags.get("syncOptimizations.batchGtceuRecipeRegistration"))
                && Files.notExists(current), "first launch reads legacy flags without migrating them");
            Files.copy(legacy, current);
            check(EarlyMixinConfig.load(dir).equals(flags), "second launch after loader migration agrees");
            Files.writeString(current, "[general]\nenabled=true\n");
            check(EarlyMixinConfig.load(dir).equals(Map.of("general.enabled", true)), "do not merge old flags");
            Files.write(current, new byte[] {(byte) 0xff});
            check(EarlyMixinConfig.load(dir).isEmpty(), "unreadable current config never revives the old file");
        } finally {
            Files.deleteIfExists(current);
            Files.deleteIfExists(legacy);
            Files.deleteIfExists(dir);
        }
    }

    private static void verifySearchWrites(ZipFile archive, ClassNode filter, String variant, String argument) throws IOException {
        ClassNode search = readOptionalClass(archive, "mezz/jei/gui/search/IElementSearch.class");
        boolean legacy = "legacy".equals(variant);
        boolean supported = FilterMixinContracts.hasSearchWriteContract(search, legacy);
        if (isEarlyForgeSearch(argument)) {
            check(!supported && !FilterMixinContracts.hasSearchWriteContract(search, false),
                "single-argument search insertion must retain JEI's native filter");
        } else if (variant != null) {
            check(supported, "released search writer " + argument);
        }
        if (legacy) {
            var plugin = new JeiOptMixinPlugin();
            var targets = targetCache(plugin);
            String name = "mezz.jei.gui.ingredients.IngredientFilter";
            targets.put(name, filter);
            targets.put("mezz.jei.gui.search.IElementSearch", search);
            String mixin = MixinRequirements.MIXIN_PACKAGE + "IngredientFilterMixin";
            check(plugin.shouldApplyMixin(name, mixin) == supported, "actual legacy filter selection " + argument);
            search.methods.removeIf(method -> method.name.equals("addAll"));
            check(!plugin.shouldApplyMixin(name, mixin), "legacy synchronous path also requires bulk insertion");
        }
        search.methods.removeIf(method -> method.name.equals("add"));
        check(!FilterMixinContracts.hasSearchWriteContract(search, false), "removed search insertion rejected");
    }

    private static void verifyLegacyLayoutTicks(ZipFile archive, String argument) throws IOException {
        String root = "mezz/jei/gui/recipes/";
        ClassNode logic = readOptionalClass(archive, root + "RecipeGuiLogic.class");
        if (logic == null || !MixinRequirements.REQUIREMENTS.get(MixinRequirements.LEGACY_RECIPE_LAYOUT_MIXIN)
            .isPresentIn(logic)) {
            check(!argument.contains("15.20."), "expected legacy layout entry point " + argument);
            return;
        }
        ClassNode screen = readOptionalClass(archive, root + "RecipesGui.class");
        ClassNode layouts = readOptionalClass(archive, root + "RecipeGuiLayouts.class");
        check(JeiOptMixinPlugin.hasLegacyLayoutTickContract(screen, layouts), "legacy visible page ticks " + argument);
        for (MethodNode method : screen.methods) {
            for (var instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.owner.equals(layouts.name)
                    && call.name.equals("tick")) {
                    call.name = "removed";
                    check(!JeiOptMixinPlugin.hasLegacyLayoutTickContract(screen, layouts),
                        "require both page and screen updates " + argument);
                    call.name = "tick";
                }
            }
        }
        layouts.methods.removeIf(method -> method.name.equals("tick"));
        check(!JeiOptMixinPlugin.hasLegacyLayoutTickContract(screen, layouts), "require layout update " + argument);
    }

    private static void verifyRecipeBookmarkIconContract() {
        String owner = "mezz/jei/gui/overlay/elements/RecipeBookmarkElement";
        check(!JeiOptMixinPlugin.hasRecipeBookmarkIconContract(null), "missing recipe bookmark element rejected");
        ClassNode element = new ClassNode();
        element.name = owner;
        check(!JeiOptMixinPlugin.hasRecipeBookmarkIconContract(element), "missing icon factory rejected");
        MethodNode factory = new MethodNode(Opcodes.ACC_PUBLIC, "createRenderOverlay",
            "()Lmezz/jei/api/gui/drawable/IDrawable;", null, null);
        element.methods.add(factory);
        check(!JeiOptMixinPlugin.hasRecipeBookmarkIconContract(element), "factory without the runtime-reading icon rejected");
        factory.instructions.add(new TypeInsnNode(Opcodes.NEW, owner + "$RecipeBookmarkIcon"));
        check(JeiOptMixinPlugin.hasRecipeBookmarkIconContract(element), "runtime-reading recipe bookmark icon factory");
        factory.access |= Opcodes.ACC_STATIC;
        check(!JeiOptMixinPlugin.hasRecipeBookmarkIconContract(element), "static icon factory rejected");
        factory.access &= ~Opcodes.ACC_STATIC;
        factory.desc = "()Ljava/lang/Object;";
        check(!JeiOptMixinPlugin.hasRecipeBookmarkIconContract(element), "changed icon factory descriptor rejected");
        factory.desc = "()Lmezz/jei/api/gui/drawable/IDrawable;";
        element.name = "mezz/jei/gui/overlay/elements/IngredientElement";
        check(!JeiOptMixinPlugin.hasRecipeBookmarkIconContract(element), "other element classes rejected");
    }

    private static void verifyLegacyGridRefreshContract() {
        check(!JeiOptMixinPlugin.hasLegacyStartupGridRefreshContract(null), "missing legacy grid rejected");
        ClassNode grid = new ClassNode();
        grid.name = "mezz/jei/gui/overlay/IngredientGridWithNavigation";
        MethodNode listener = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC,
            "lambda$new$0", "(Lmezz/jei/common/config/IClientConfig;)V", null, null);
        grid.methods.add(listener);
        check(!JeiOptMixinPlugin.hasLegacyStartupGridRefreshContract(grid), "empty listener rejected");
        listener.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, grid.name, "isActive", "()Z", false));
        listener.instructions.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE,
            "mezz/jei/common/config/IClientConfig", "isAddingBookmarksToFrontEnabled", "()Z", true));
        listener.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, grid.name, "updateLayout", "(Z)V", false));
        check(JeiOptMixinPlugin.hasLegacyStartupGridRefreshContract(grid), "verified JEI 15/19 grid-only listener");
        listener.desc = "()V";
        check(!JeiOptMixinPlugin.hasLegacyStartupGridRefreshContract(grid), "changed captured argument rejected");
        listener.desc = "(Lmezz/jei/common/config/IClientConfig;)V";
        var fieldWrite = new org.objectweb.asm.tree.FieldInsnNode(Opcodes.PUTFIELD, grid.name, "unknownState", "Z");
        listener.instructions.add(fieldWrite);
        check(!JeiOptMixinPlugin.hasLegacyStartupGridRefreshContract(grid), "unknown field writes are not deferred");
        listener.instructions.remove(fieldWrite);
        listener.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "other/Handler", "changeState", "()V", false));
        check(!JeiOptMixinPlugin.hasLegacyStartupGridRefreshContract(grid), "unrelated side effects are not deferred");
    }

    private static void verifyFrameLimiterHook() throws IOException {
        String owner = "net/minecraft/client/FramerateLimiter";
        if (TooltipAbiTest.class.getResource("/" + owner + ".class") == null) {
            return; // Earlier clients use the RenderSystem limiter.
        }
        var mc = new ClassNode();
        var hook = new ClassNode();
        try (var game = TooltipAbiTest.class.getResourceAsStream("/net/minecraft/client/Minecraft.class");
             var mixin = TooltipAbiTest.class.getResourceAsStream(
                 "/com/tonywww/jeioptimize/platform/mixin/ClientTickHookMixin.class")) {
            new ClassReader(game).accept(mc, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            new ClassReader(mixin).accept(hook, ClassReader.SKIP_CODE);
        }
        var handler = hook.methods.stream().filter(m -> m.name.equals("jeiOptimize$beforeLimit")).findFirst().orElseThrow();
        var modifier = handler.visibleAnnotations.stream()
            .filter(a -> a.desc.endsWith("/ModifyArg;")).findFirst().orElseThrow();
        Object selectors = modifier.values.get(modifier.values.indexOf("method") + 1);
        for (var method : mc.methods) {
            for (var op : method.instructions) {
                if (op instanceof MethodInsnNode call && call.owner.equals(owner)
                    && call.name.equals("limitDisplayFPS") && call.desc.equals("(I)V")) {
                    check(List.of(method.name + method.desc).equals(selectors),
                        "frame slack must target the actual limiter caller " + method.name);
                    return;
                }
            }
        }
        throw new AssertionError("Client has no known frame limiter call");
    }

    private static void verifyRecipeIndexGetters() throws IOException {
        // The 1.21.1 remapper used to bind all three handlers to get(Object) from the compile classpath.
        String remapped = System.getProperty("jet.abi.remappedJar");
        var descriptors = Map.of("Legacy", RecipeIndexContract.LEGACY_GET,
            "Exact", RecipeIndexContract.EXACT_GET, "Grouped", RecipeIndexContract.GROUPED_GET);
        try (ZipFile jar = remapped == null ? null : new ZipFile(remapped)) {
            for (var variant : descriptors.entrySet()) {
                String path = "com/tonywww/jeioptimize/platform/mixin/SharedRecipeIndexMixin$" + variant.getKey() + ".class";
                ClassNode mixin;
                if (jar != null) {
                    mixin = readOptionalClass(jar, path);
                    check(mixin != null, "Missing " + path + " in " + remapped);
                } else {
                    try (InputStream source = TooltipAbiTest.class.getResourceAsStream("/" + path)) {
                        check(source != null, "Missing " + path);
                        mixin = new ClassNode();
                        new ClassReader(source).accept(mixin, ClassReader.SKIP_CODE);
                    }
                }
                var handler = mixin.methods.stream().filter(method -> method.name.equals("jet$get")).findFirst().orElseThrow();
                var inject = handler.visibleAnnotations.stream().filter(annotation -> annotation.desc.equals(
                    "Lorg/spongepowered/asm/mixin/injection/Inject;")).findFirst().orElseThrow();
                String descriptor = variant.getValue();
                check(List.of("get" + descriptor).equals(inject.values.get(inject.values.indexOf("method") + 1)),
                    path + " must target get" + descriptor);
                check(handler.desc.equals(descriptor.replace(")Ljava/util/List;",
                    "Lorg/spongepowered/asm/mixin/injection/callback/CallbackInfoReturnable;)V")),
                    path + " callback must accept the selected JEI getter arguments");
            }
        }
    }

    private static void verifyPluginCallbackRoutingContract() throws IOException {
        String descriptor = "(Ljava/lang/String;Ljava/util/List;Ljava/util/function/Consumer;)V";
        check(!JeiOptMixinPlugin.hasPluginCallbackRoutingContract(null), "missing plugin caller rejected");
        ClassNode caller = new ClassNode();
        check(!JeiOptMixinPlugin.hasPluginCallbackRoutingContract(caller), "missing callback method rejected");
        MethodNode callback = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC,
            "callOnPlugins", descriptor, null, null);
        caller.methods.add(callback);
        check(!JeiOptMixinPlugin.hasPluginCallbackRoutingContract(caller), "callback without code rejected");
        callback.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "PluginCaller",
            "emi$callOnPlugins", "(Ljava/util/function/Consumer;Ljava/lang/Object;Ljava/lang/String;"
                + "Ljava/util/List;Ljava/util/function/Consumer;)V", false));
        callback.instructions.add(new InsnNode(Opcodes.RETURN));
        check(JeiOptMixinPlugin.hasPluginCallbackRoutingContract(caller),
            "an EMI Redirect must not disable callback argument routing");
        check(!JeiOptMixinPlugin.hasPluginTimerEndContract(caller), "missing timer keeps the in-callback wait");
        String timer = "mezz/jei/library/load/PluginCallerTimer";
        callback.instructions.insertBefore(callback.instructions.getLast(),
            new MethodInsnNode(Opcodes.INVOKEVIRTUAL, timer, "end", "()V", false));
        check(JeiOptMixinPlugin.hasPluginTimerEndContract(caller), "one timer boundary after a redirected callback");
        callback.instructions.insertBefore(callback.instructions.getLast(),
            new MethodInsnNode(Opcodes.INVOKEVIRTUAL, timer, "end", "()V", false));
        check(!JeiOptMixinPlugin.hasPluginTimerEndContract(caller), "ambiguous timer keeps the in-callback wait");
        callback.access = Opcodes.ACC_PUBLIC;
        check(!JeiOptMixinPlugin.hasPluginCallbackRoutingContract(caller), "instance callback rejected");
        callback.access |= Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT;
        check(!JeiOptMixinPlugin.hasPluginCallbackRoutingContract(caller), "abstract callback rejected");
        callback.access = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC | Opcodes.ACC_NATIVE;
        check(!JeiOptMixinPlugin.hasPluginCallbackRoutingContract(caller), "native callback rejected");
        callback.access = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC;
        callback.desc = "(Ljava/lang/String;Ljava/util/List;Ljava/util/function/Consumer;)Z";
        check(!JeiOptMixinPlugin.hasPluginCallbackRoutingContract(caller), "changed callback descriptor rejected");

        try (InputStream source = TooltipAbiTest.class.getResourceAsStream(
            "/com/tonywww/jeioptimize/platform/mixin/PluginCallerMixin.class")) {
            check(source != null, "plugin caller mixin exists");
            ClassNode mixin = new ClassNode();
            new ClassReader(source).accept(mixin, 0);
            var handler = mixin.methods.stream().filter(method -> method.name.equals("jeiOptimize$wrapPluginCall"))
                .findFirst().orElseThrow();
            var modifier = handler.visibleAnnotations.stream().filter(annotation -> annotation.desc.equals(
                "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;")).findFirst().orElseThrow();
            check(modifier.values.get(modifier.values.indexOf("method") + 1)
                .equals(java.util.List.of("callOnPlugins" + descriptor)), "callback selector matches its ABI gate");
            check(Boolean.TRUE.equals(modifier.values.get(modifier.values.indexOf("argsOnly") + 1)),
                "route the callback argument without relying on local variable debug data");
            check(Integer.valueOf(0).equals(modifier.values.get(modifier.values.indexOf("ordinal") + 1)),
                "wrap the sole Consumer argument");
            var at = (org.objectweb.asm.tree.AnnotationNode) modifier.values.get(modifier.values.indexOf("at") + 1);
            check("HEAD".equals(at.values.get(at.values.indexOf("value") + 1)), "wrap before plugin filtering");
            var wait = mixin.methods.stream().filter(method -> method.name.equals("jeiOptimize$awaitFilterAfterTimer"))
                .findFirst().orElseThrow();
            var inject = wait.visibleAnnotations.stream().filter(annotation -> annotation.desc.equals(
                "Lorg/spongepowered/asm/mixin/injection/Inject;")).findFirst().orElseThrow();
            var points = (java.util.List<?>) inject.values.get(inject.values.indexOf("at") + 1);
            var end = (org.objectweb.asm.tree.AnnotationNode) points.get(0);
            check(("L" + timer + ";end()V").equals(end.values.get(end.values.indexOf("target") + 1))
                && "AFTER".equals(((String[]) end.values.get(end.values.indexOf("shift") + 1))[1]),
                "index wait must follow timer.end()");
            check(Integer.valueOf(0).equals(inject.values.get(inject.values.indexOf("require") + 1)),
                "missing timer must not prevent plugin routing");
            check(mixin.methods.stream().filter(method -> method.visibleAnnotations != null)
                .flatMap(method -> method.visibleAnnotations.stream()).noneMatch(annotation -> annotation.desc.equals(
                    "Lorg/spongepowered/asm/mixin/injection/Redirect;")), "do not compete with EMI's Redirect");
        }
    }

    private static void verifyNativeSearchBuilderContract() throws IOException {
        String constructor = "(Lmezz/jei/gui/search/ElementPrefixParser;)V";
        check(!FilterMixinContracts.hasNativeSearchBuilderContract(null), "missing native search class rejected");
        ClassNode search = new ClassNode();
        MethodNode oldConstructor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", constructor, null, null);
        search.methods.add(oldConstructor);
        check(!FilterMixinContracts.hasNativeSearchBuilderContract(search), "constructor without builder rejected");
        MethodNode newConstructor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>",
            "(Lmezz/jei/gui/search/ElementPrefixParser;Ljava/util/Collection;Lmezz/jei/api/runtime/IIngredientManager;)V", null, null);
        search.methods.add(newConstructor);
        newConstructor.instructions.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE,
            "mezz/jei/api/search/ISearchStorageBuilder", "build", "()Lmezz/jei/api/search/ISearchStorage;", true));
        check(!FilterMixinContracts.hasNativeSearchBuilderContract(search), "builder in different constructor rejected (issue #10)");
        oldConstructor.instructions.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE,
            "mezz/jei/api/search/ISearchStorageBuilder", "build", "()Lmezz/jei/api/search/ISearchStorage;", true));
        check(FilterMixinContracts.hasNativeSearchBuilderContract(search), "builder in exact injection constructor accepted");
        search.methods.remove(oldConstructor);
        check(!FilterMixinContracts.hasNativeSearchBuilderContract(search), "new constructor alone rejected");

        try (InputStream source = TooltipAbiTest.class.getResourceAsStream("/com/tonywww/jeioptimize/platform/mixin/JeiNativeSearchBuilderMixin.class")) {
            check(source != null, "native search builder mixin exists");
            ClassNode mixin = new ClassNode();
            new ClassReader(source).accept(mixin, 0);
            MethodNode handler = mixin.methods.stream().filter(method -> method.name.equals("jeiopt$retainBulkBuilder"))
                .findFirst().orElseThrow();
            var wrap = handler.visibleAnnotations.stream()
                .filter(annotation -> annotation.desc.equals("Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;"))
                .findFirst().orElseThrow();
            int methodIndex = wrap.values.indexOf("method");
            check(methodIndex >= 0 && wrap.values.get(methodIndex + 1).equals(java.util.List.of("<init>" + constructor)),
                "compiled injector and compatibility gate must use the same exact constructor");
        }
    }

    private static void verifyModernIngredientFilterConstructorContract() throws IOException {
        check(!FilterMixinContracts.hasModernIngredientFilterConstructorContract(null), "missing filter class rejected");
        ClassNode filter = new ClassNode();
        filter.methods.add(new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "createElementSearch",
            "(Lmezz/jei/common/config/IClientConfig;Lmezz/jei/gui/search/ElementPrefixParser;Ljava/util/List;"
                + "Lmezz/jei/api/runtime/IIngredientManager;)Lmezz/jei/gui/search/IElementSearch;", null, null));
        check(!FilterMixinContracts.hasModernIngredientFilterConstructorContract(filter), "factory alone cannot validate a constructor injection");
        try (InputStream source = TooltipAbiTest.class.getResourceAsStream("/com/tonywww/jeioptimize/platform/mixin/IngredientFilterModernMixin.class")) {
            check(source != null, "modern ingredient filter mixin exists");
            ClassNode mixin = new ClassNode();
            new ClassReader(source).accept(mixin, 0);
            int handlers = 0;
            for (MethodNode handler : mixin.methods) {
                if (!handler.name.equals("jeiopt$deferElementSearch") && !handler.name.equals("jeiopt$scheduleAsyncBuild")) {
                    continue;
                }
                for (var annotation : handler.visibleAnnotations) {
                    int methodIndex = annotation.values == null ? -1 : annotation.values.indexOf("method");
                    if (methodIndex < 0) { continue; }
                    var selectors = (java.util.List<?>) annotation.values.get(methodIndex + 1);
                    check(selectors.size() == 1, "one exact filter constructor target");
                    String selector = (String) selectors.get(0);
                    check(selector.startsWith("<init>("), "filter injector must name a constructor descriptor explicitly");
                    ClassNode target = new ClassNode();
                    MethodNode constructor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", selector.substring(6), null, null);
                    target.methods.add(constructor);
                    check(FilterMixinContracts.hasModernIngredientFilterConstructorContract(target), "compiled filter injector matches its gate");
                    constructor.desc = "(Ljava/lang/Object;)V";
                    check(!FilterMixinContracts.hasModernIngredientFilterConstructorContract(target), "changed filter constructor rejected");
                    handlers++;
                }
            }
            check(handlers == 2, "both filter constructor injections verified");
        }
    }

    private static void verifyRenderPreparationGuard() throws IOException {
        ClassNode internal = new ClassNode();
        check(!JeiOptMixinPlugin.hasRuntimeAccessContract(internal), "missing nullable runtime field rejected");
        FieldNode field = new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC,
            "jeiRuntime", "Lmezz/jei/api/runtime/IJeiRuntime;", null, null);
        internal.fields.add(field);
        check(JeiOptMixinPlugin.hasRuntimeAccessContract(internal), "nullable runtime field accepted");
        field.access = Opcodes.ACC_PRIVATE;
        check(!JeiOptMixinPlugin.hasRuntimeAccessContract(internal), "instance runtime field rejected");
        field.access |= Opcodes.ACC_STATIC;
        field.desc = "Ljava/lang/Object;";
        check(!JeiOptMixinPlugin.hasRuntimeAccessContract(internal), "changed field type rejected");
        try (InputStream source = TooltipAbiTest.class.getResourceAsStream("/com/tonywww/jeioptimize/platform/mixin/JeiGuiRenderGuardMixin.class")) {
            check(source != null, "render guard class exists");
            ClassNode guard = new ClassNode();
            new ClassReader(source).accept(guard, 0);
            MethodNode preparation = guard.methods.stream()
                .filter(method -> method.name.equals("jeiOptimize$skipJeiRenderPreparationUntilRuntimeReady")).findFirst().orElseThrow();
            boolean targetsPreparation = false;
            boolean cancellable = false;
            boolean atHead = false;
            for (var annotation : preparation.visibleAnnotations) {
                if (!annotation.desc.equals("Lorg/spongepowered/asm/mixin/injection/Inject;")) { continue; }
                for (int index = 0; index < annotation.values.size(); index += 2) {
                    String key = (String) annotation.values.get(index);
                    Object value = annotation.values.get(index + 1);
                    if (key.equals("method")) {
                        targetsPreparation = ((java.util.List<?>) value).contains("updateForScreenRender(Lnet/minecraft/client/gui/screens/Screen;II)V");
                    } else if (key.equals("cancellable")) {
                        cancellable = Boolean.TRUE.equals(value);
                    } else if (key.equals("at")) {
                        var at = (org.objectweb.asm.tree.AnnotationNode) ((java.util.List<?>) value).get(0);
                        atHead = at.values.contains("HEAD");
                    }
                }
            }
            check(targetsPreparation && cancellable && atHead, "render preparation must be guarded before layout construction");
            boolean checksRuntime = false;
            boolean checksLifecycle = false;
            for (var instruction : preparation.instructions) {
                if (instruction instanceof MethodInsnNode call) {
                    checksRuntime |= call.owner.equals("com/tonywww/jeioptimize/platform/mixin/accessor/JeiRuntimeAccessor")
                        && call.name.equals("jeiopt$getNullableRuntime");
                    checksLifecycle |= call.name.equals("blocksJeiRendering") && call.desc.equals("(Z)Z");
                }
            }
            check(checksRuntime && checksLifecycle, "render preparation checks actual runtime and startup lifecycle");
        }
    }

    private static boolean verifyCompatibilityArchive(String argument) throws IOException {
        int separator = argument.indexOf('=');
        if (separator < 0) {
            return false;
        }
        String kind = argument.substring(0, separator);
        Path path = Path.of(argument.substring(separator + 1));
        if ("jec".equals(kind)) {
            try {
                com.tonywww.jeioptimize.platform.index.client.TooltipJecSearchBuildTest.main(new String[]{path.toString()});
            } catch (Exception failure) {
                throw new IOException("Could not inspect " + path, failure);
            }
            return true;
        }
        if ("publication".equals(kind)) {
            TooltipPublicationCallbackContractTest.main(new String[]{path.toString()});
            return true;
        }
        Map<String, ClassNode> targets = new HashMap<>();
        try (ZipFile archive = new ZipFile(path.toFile())) {
            if (kind.equals("create")) {
                check(CreateExclusionContract.supports(
                    readOptionalClass(archive, "com/simibubi/create/compat/jei/CreateJEI$CategoryBuilder.class"),
                    readOptionalClass(archive, "com/simibubi/create/compat/jei/CreateJEI.class")), "Create cooking exclusions");
                return true;
            }
            String prefix = switch (kind) {
                case "minecolonies" -> "com/minecolonies/";
                case "irons-supported", "irons-unsupported" -> "io/redspace/ironsspellbooks/";
                case "mekanism121" -> "mekanism/";
                default -> throw new IllegalArgumentException("Unknown compatibility fixture: " + kind);
            };
            var entries = archive.entries();
            while (entries.hasMoreElements()) {
                var entry = entries.nextElement();
                String name = entry.getName();
                if (!name.startsWith(prefix) || !name.endsWith(".class")) {
                    continue;
                }
                try (InputStream source = archive.getInputStream(entry)) {
                    ClassNode target = new ClassNode();
                    new ClassReader(source).accept(target, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                    targets.put(target.name.replace('/', '.'), target);
                }
            }
        }
        if (kind.equals("minecolonies")) {
            check(targets.containsKey("com.minecolonies.core.compatibility.jei.JEIPlugin"), "MineColonies fixture contains plugin");
            assertMineColonies(targets, true, false, "released core without Tweaks: " + path.getFileName());
            check(JeiOptMixinPlugin.hasMineColoniesAttributeContract(targets.get("com.minecolonies.api.util.ItemStackUtils")),
                "released MineColonies attribute repair: " + path.getFileName());
        } else if (kind.equals("mekanism121")) {
            check(targets.containsKey("mekanism.client.recipe_viewer.jei.MekanismJEI"), "Mekanism fixture contains JEI plugin");
            check(JeiOptMixinPlugin.hasMekanismLiquificationContract(targets::get),
                "NeoForge 1.21.1 liquification contract: " + path.getFileName());
            check(!JeiOptMixinPlugin.hasMekanismNutritionalContract(targets::get),
                "Forge 1.20.1 contract rejects NeoForge 1.21.1 release: " + path.getFileName());
        } else {
            check(targets.containsKey("io.redspace.ironsspellbooks.jei.ArcaneAnvilRecipeMaker"), "Iron's Spells fixture contains maker");
            assertIronsSpells(targets, kind.equals("irons-supported"), "released recipe contract: " + path.getFileName());
        }
        System.out.println("Compatibility ABI verified: " + kind + " " + path.getFileName());
        return true;
    }

    private static void verifyStorageInMotionSubtypeClassification() {
        String descriptor = "(Lmezz/jei/api/registration/ISubtypeRegistration;)V";
        String table = "/compat/recipeviewers/common/subtypes/SubtypeInterpreters";
        check(JeiOptMixinPlugin.classifyStorageInMotionSubtypes(null) == JeiOptMixinPlugin.StorageInMotionSubtypes.NOT_INSTALLED,
            "missing Storage in Motion plugin");
        ClassNode shared = new ClassNode();
        MethodNode sharedMethod = new MethodNode(Opcodes.ACC_PUBLIC, "registerItemSubtypes", descriptor, null, null);
        sharedMethod.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/p3pp3rf1y/sophisticatedstorage" + table,
            "getSubtypeInterpreters", "()Ljava/util/Map;", false));
        shared.methods.add(sharedMethod);
        check(JeiOptMixinPlugin.classifyStorageInMotionSubtypes(shared) == JeiOptMixinPlugin.StorageInMotionSubtypes.SHARED_TABLE,
            "shared Sophisticated Storage subtype table keeps the guard");
        ClassNode own = new ClassNode();
        MethodNode ownMethod = new MethodNode(Opcodes.ACC_PUBLIC, "registerItemSubtypes", descriptor, null, null);
        ownMethod.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/p3pp3rf1y/sophisticatedstorageinmotion" + table,
            "getSubtypeInterpreters", "()Ljava/util/Map;", false));
        own.methods.add(ownMethod);
        check(JeiOptMixinPlugin.classifyStorageInMotionSubtypes(own) == JeiOptMixinPlugin.StorageInMotionSubtypes.OWN_TABLE,
            "own subtype table needs no guard");
        ownMethod.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "net/p3pp3rf1y/sophisticatedstorage" + table,
            "getSubtypeInterpreters", "()Ljava/util/Map;", false));
        check(JeiOptMixinPlugin.classifyStorageInMotionSubtypes(own) == JeiOptMixinPlugin.StorageInMotionSubtypes.SHARED_TABLE,
            "reading both tables keeps the guard");
        check(JeiOptMixinPlugin.classifyStorageInMotionSubtypes(new ClassNode()) == JeiOptMixinPlugin.StorageInMotionSubtypes.SHARED_TABLE,
            "unknown plugin shape falls back to the ABI check");
    }

    private static void verifyAliManagedWait() {
        String target = "com.yanny.ali.compatibility.common.GenericUtils";
        String mixin = "com.tonywww.jeioptimize.platform.mixin.compat.ali.AliGenericUtilsMixin";
        var plugin = new JeiOptMixinPlugin();
        var cache = targetCache(plugin);
        cache.put(target, null);
        check(!plugin.shouldApplyMixin(target, mixin), "do not ask Mixin to resolve missing ALI");
        var utils = new ClassNode();
        cache.put(target, utils);
        var method = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "register",
            "(Ljava/lang/Object;Ljava/util/function/BiConsumer;)V", null, null);
        utils.methods.add(method);
        var wait = new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "java/util/concurrent/CompletableFuture", "get",
            "()Ljava/lang/Object;", false);
        method.instructions.add(wait);
        check(!plugin.shouldApplyMixin(target, mixin), "no redirect for untimed waits");
        wait.desc = "(JLjava/util/concurrent/TimeUnit;)Ljava/lang/Object;";
        check(plugin.shouldApplyMixin(target, mixin), "preserve ALI timed registration wait");
        method.access &= ~Opcodes.ACC_STATIC;
        check(!plugin.shouldApplyMixin(target, mixin), "only static registration is supported");
    }

    private static void verifyMineColoniesAttributeContract() {
        check(!JeiOptMixinPlugin.hasMineColoniesAttributeContract(null), "missing attribute helper rejected");
        ClassNode target = new ClassNode();
        MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "getItemStackAttributeValue",
            "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/ai/attributes/Attribute;)D", null, null);
        target.methods.add(method);
        MethodInsnNode collection = new MethodInsnNode(Opcodes.INVOKEINTERFACE, "com/google/common/collect/Multimap", "get",
            "(Ljava/lang/Object;)Ljava/util/Collection;", true);
        method.instructions.add(collection);
        MethodInsnNode iteration = new MethodInsnNode(Opcodes.INVOKEINTERFACE, "java/util/Collection", "forEach", "(Ljava/util/function/Consumer;)V", true);
        method.instructions.add(iteration);
        String instance = "net/minecraft/world/entity/ai/attributes/AttributeInstance";
        MethodInsnNode constructor = new MethodInsnNode(Opcodes.INVOKESPECIAL, instance, "<init>",
            "(Lnet/minecraft/world/entity/ai/attributes/Attribute;Ljava/util/function/Consumer;)V", false);
        method.instructions.insert(constructor);
        MethodInsnNode value = new MethodInsnNode(Opcodes.INVOKEVIRTUAL, instance, "getValue", "()D", false);
        method.instructions.add(value);
        check(!JeiOptMixinPlugin.hasMineColoniesAttributeContract(target), "missing modifier consumer rejected");
        Handle bootstrap = new Handle(Opcodes.H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", "metafactory", "()V", false);
        InvokeDynamicInsnNode consumer = new InvokeDynamicInsnNode("accept", "(L" + instance + ";)Ljava/util/function/Consumer;", bootstrap,
            new Handle(Opcodes.H_INVOKEVIRTUAL, instance, "addTransientModifier", "(Lnet/minecraft/world/entity/ai/attributes/AttributeModifier;)V", false));
        method.instructions.add(consumer);
        check(JeiOptMixinPlugin.hasMineColoniesAttributeContract(target), "named attribute contract");
        value.name = "m_22135_";
        consumer.bsmArgs[0] = new Handle(Opcodes.H_INVOKEVIRTUAL, instance, "m_22118_", "(Lnet/minecraft/world/entity/ai/attributes/AttributeModifier;)V", false);
        check(JeiOptMixinPlugin.hasMineColoniesAttributeContract(target), "production attribute contract");
        method.instructions.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, "com/google/common/collect/Multimap", "get", collection.desc, true));
        check(!JeiOptMixinPlugin.hasMineColoniesAttributeContract(target), "ambiguous collection rejected");
        method.instructions.remove(method.instructions.getLast());
        method.instructions.remove(constructor);
        check(!JeiOptMixinPlugin.hasMineColoniesAttributeContract(target), "missing temporary instance rejected");
        method.instructions.insert(constructor);
        method.access = Opcodes.ACC_PUBLIC;
        check(!JeiOptMixinPlugin.hasMineColoniesAttributeContract(target), "nonstatic helper rejected");
        method.access |= Opcodes.ACC_STATIC;
        iteration.name = "unrecognized";
        check(!JeiOptMixinPlugin.hasMineColoniesAttributeContract(target), "unknown iteration rejected");
    }

    private static void verifyIronsSpellsContracts() {
        String root = "io.redspace.ironsspellbooks.";
        String recipe = root + "jei.ArcaneAnvilJeiRecipe";
        String tuple = recipe + "$Tuple";
        Map<String, ClassNode> targets = new HashMap<>();
        MethodNode maker = member(targets, root + "jei.ArcaneAnvilRecipeMaker", "getRecipes",
            "(Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;Lio/redspace/ironsspellbooks/jei/JeiPlugin$ItemFinder;)Ljava/util/List;");
        maker.access = Opcodes.ACC_STATIC;
        assertIronsSpells(targets, false, "old recipe class missing disables both patches");
        MethodNode items = member(targets, recipe, "getRecipeItems", "()Lio/redspace/ironsspellbooks/jei/ArcaneAnvilJeiRecipe$Tuple;");
        targets.get(recipe).fields.add(new FieldNode(0, "leftItem", "Lnet/minecraft/world/item/Item;", null, null));
        targets.get(recipe).fields.add(new FieldNode(0, "rightItem", "Lnet/minecraft/world/item/Item;", null, null));
        MethodNode constructor = member(targets, tuple, "<init>", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V");
        MethodNode enabledSpells = member(targets, root + "api.registry.SpellRegistry", "getEnabledSpells", "()Ljava/util/List;");
        enabledSpells.access |= Opcodes.ACC_STATIC;
        member(targets, root + "api.spells.AbstractSpell", "getSpellId", "()Ljava/lang/String;");
        member(targets, root + "api.spells.AbstractSpell", "getMinLevel", "()I");
        member(targets, root + "api.spells.AbstractSpell", "getMaxLevel", "()I");
        MethodNode container = member(targets, root + "api.spells.ISpellContainer", "createScrollContainer",
            "(Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;ILnet/minecraft/world/item/ItemStack;)Lio/redspace/ironsspellbooks/api/spells/ISpellContainer;");
        container.access |= Opcodes.ACC_STATIC;
        ClassNode registry = new ClassNode();
        targets.put(root + "registries.ItemRegistry", registry);
        FieldNode scroll = new FieldNode(Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC, "SCROLL", "Lnet/minecraftforge/registries/RegistryObject;", null, null);
        registry.fields.add(scroll);
        assertIronsSpells(targets, true, "complete Forge contract");
        scroll.desc = "Lnet/neoforged/neoforge/registries/DeferredHolder;";
        assertIronsSpells(targets, true, "complete NeoForge contract");
        scroll.access = Opcodes.ACC_PUBLIC;
        assertIronsSpells(targets, false, "nonstatic scroll rejected");
        scroll.access |= Opcodes.ACC_STATIC;
        scroll.desc = "Ljava/lang/Object;";
        assertIronsSpells(targets, false, "unknown holder rejected");
        scroll.desc = "Lnet/minecraftforge/registries/RegistryObject;";
        enabledSpells.access = Opcodes.ACC_PUBLIC;
        assertIronsSpells(targets, false, "instance factory rejected");
        enabledSpells.access |= Opcodes.ACC_STATIC;
        container.access = Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC;
        assertIronsSpells(targets, false, "private reflection API rejected");
        container.access = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC;
        FieldNode leftItem = targets.get(recipe).fields.get(0);
        leftItem.access = Opcodes.ACC_STATIC;
        assertIronsSpells(targets, false, "static recipe state rejected");
        leftItem.access = 0;
        for (Map.Entry<String, ClassNode> entry : Map.copyOf(targets).entrySet()) {
            targets.remove(entry.getKey());
            assertIronsSpells(targets, false, "missing dependency: " + entry.getKey());
            targets.put(entry.getKey(), entry.getValue());
        }
        String oldDescriptor = items.desc;
        items.desc = "()Ljava/lang/Object;";
        assertIronsSpells(targets, false, "changed recipe return rejected");
        items.desc = oldDescriptor;
        constructor.desc = "(Ljava/util/List;Ljava/util/List;Ljava/util/List;)V";
        assertIronsSpells(targets, false, "changed tuple constructor rejected");
        constructor.desc = "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V";
        maker.desc = "()Ljava/util/List;";
        assertIronsSpells(targets, false, "changed maker descriptor rejected");
    }

    private static void assertIronsSpells(Map<String, ClassNode> targets, boolean expected, String message) {
        for (String mixin : java.util.List.of(
            "compat.irons.IronsSpellsArcaneAnvilMakerMixin", "compat.irons.IronsSpellsArcaneAnvilRecipeMixin")) {
            check(JeiOptMixinPlugin.hasCompatibilityContract(mixin, targets::get) == expected, message + ": " + mixin);
        }
    }

    private static void verifyMineColoniesContracts() {
        String root = "com.minecolonies.";
        String plugin = root + "core.compatibility.jei.JEIPlugin";
        String analyzer = root + "core.colony.crafting.ToolsAnalyzer";
        String equipment = root + "api.equipment.registry.EquipmentTypeEntry";
        String extension = "steve_gall.minecolonies_tweaks.api.common.tool.ToolTypeExtension";
        String tags = "steve_gall.minecolonies_tweaks.api.common.tool.ToolTypeTags";
        String stack = "Lnet/minecraft/world/item/ItemStack;";
        Map<String, ClassNode> targets = new HashMap<>();
        MethodNode registration = member(targets, plugin, "registerRecipes", "(Lmezz/jei/api/registration/IRecipeRegistration;)V");
        registration.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
            "com/minecolonies/core/compatibility/jei/ToolRecipeCategory", "findRecipes", "()Ljava/util/List;", false));
        MethodNode find = member(targets, analyzer, "findTools", "()Ljava/util/List;");
        find.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, equipment.replace('.', '/'), "checkIsEquipment", "(" + stack + ")Z", false));
        MethodNode add = member(targets, analyzer, "tryAddingToolWithLevel", "(Ljava/util/Map;Lcom/minecolonies/api/equipment/registry/EquipmentTypeEntry;" + stack + ")V");
        add.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, equipment.replace('.', '/'), "getMiningLevel", "(" + stack + ")I", false));
        member(targets, equipment, "checkIsEquipment", "(" + stack + ")Z");
        MethodNode level = member(targets, equipment, "getMiningLevel", "(" + stack + ")I");
        assertMineColonies(targets, true, false, "without optional Tweaks");
        level.instructions.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, "java/util/function/BiPredicate",
            "test", "(Ljava/lang/Object;Ljava/lang/Object;)Z", true));
        assertToolMixins(targets, false, false, "direct predicate never checks the same equipment twice");
        level.instructions.clear();
        level.instructions.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, equipment.replace('.', '/'),
            "checkIsEquipment", "(" + stack + ")Z", false));
        assertToolMixins(targets, true, true, "verified mining level recheck");
        level.instructions.clear();
        member(targets, extension, "isCustomTool", "(" + stack + ")Z");
        member(targets, extension, "getTagLevel", "(" + stack + ")I");
        member(targets, extension, "getCustomLevel", "(" + stack + ")I");
        assertMineColonies(targets, true, false, "partial Tweaks rejected independently");
        MethodNode blacklist = member(targets, tags, "isInBlacklist", "(" + stack + "Lnet/minecraft/resources/ResourceLocation;)Z");
        assertMineColonies(targets, true, true, "complete Tweaks");
        assertToolMixins(targets, true, false, "Tweaks needs its scope even without an equipment recheck");
        blacklist.desc = "()Z";
        assertMineColonies(targets, true, false, "changed Tweaks descriptor");
        targets.remove(equipment);
        assertMineColonies(targets, false, false, "missing core rejects all");
        member(targets, equipment, "checkIsEquipment", "(" + stack + ")Z");
        member(targets, equipment, "getMiningLevel", "(" + stack + ")I");
        find.instructions.clear();
        assertMineColonies(targets, false, false, "changed core call graph");
    }

    private static void assertToolMixins(Map<String, ClassNode> targets, boolean scope, boolean cache, String reason) {
        var plugin = new JeiOptMixinPlugin();
        var nodes = targetCache(plugin);
        nodes.putAll(targets);
        nodes.putIfAbsent(MixinRequirements.MINECOLONIES_TWEAKS_EXTENSION_CLASS, null);
        nodes.putIfAbsent(MixinRequirements.MINECOLONIES_TWEAKS_TAGS_CLASS, null);
        check(plugin.shouldApplyMixin(MixinRequirements.MINECOLONIES_JEI_PLUGIN_CLASS,
            MixinRequirements.MINECOLONIES_JEI_PLUGIN_MIXIN) == scope, reason + " (scope)");
        check(plugin.shouldApplyMixin(MixinRequirements.MINECOLONIES_EQUIPMENT_TYPE_CLASS,
            MixinRequirements.MINECOLONIES_EQUIPMENT_TYPE_MIXIN) == cache, reason + " (cache)");
    }

    private static void assertMineColonies(Map<String, ClassNode> targets, boolean core, boolean tweaks, String message) {
        for (String mixin : java.util.List.of(
            "compat.minecolonies.MineColoniesJeiPluginMixin", "compat.minecolonies.MineColoniesEquipmentTypeEntryMixin")) {
            check(JeiOptMixinPlugin.hasCompatibilityContract(mixin, targets::get) == core, message + ": " + mixin);
        }
        for (String mixin : java.util.List.of(
            "compat.minecolonies.MineColoniesTweaksToolTypeExtensionMixin", "compat.minecolonies.MineColoniesTweaksToolTypeTagsMixin")) {
            check(JeiOptMixinPlugin.hasCompatibilityContract(mixin, targets::get) == tweaks, message + ": " + mixin);
        }
    }

    private static MethodNode member(Map<String, ClassNode> targets, String owner, String name, String descriptor) {
        MethodNode method = new MethodNode(Opcodes.ACC_PUBLIC, name, descriptor, null, null);
        targets.computeIfAbsent(owner, ignored -> new ClassNode()).methods.add(method);
        return method;
    }

    private static void verifyRepresentativeRecipeContracts(ZipFile archive, String argument) throws IOException {
        ClassNode anvil = readOptionalClass(archive, "mezz/jei/library/plugins/vanilla/anvil/AnvilRecipeMaker.class");
        ClassNode enchantment = readOptionalClass(archive,
            "mezz/jei/library/plugins/vanilla/anvil/AnvilRecipeMaker$EnchantmentData.class");
        ClassNode grindstone = readOptionalClass(archive,
            "mezz/jei/library/plugins/vanilla/grindstone/GrindstoneRecipeMaker.class");
        boolean anvilSupported = JeiOptMixinPlugin.hasAnvilRepresentativeContract(anvil, enchantment);
        boolean grindstoneSupported = JeiOptMixinPlugin.hasGrindstoneRepresentativeContract(grindstone);
        System.out.println("Representative recipe ABI: " + Path.of(argument).getFileName() + " anvil=" + anvilSupported
            + " grindstone=" + grindstoneSupported
            + " variant=" + (grindstone == null ? "none" : JeiOptMixinPlugin.detectGrindstoneVariant(grindstone)));
        if (argument.contains("-neoforge-19.")) {
            check(anvilSupported, "NeoForge 1.21.1 anvil representative contract " + argument);
            check(grindstoneSupported, "NeoForge 1.21.1 grindstone representative contract " + argument);
        }
    }

    private static void verifyStructuralHooks(ZipFile archive, String argument) throws IOException {
        if (!argument.endsWith("15.20.0.116.jar") && !argument.endsWith("15.74.0.228.jar")
            && !argument.endsWith("29.43.0.106.jar")) return;
        var cache = new HashMap<String, ClassNode>();
        java.util.function.Function<String, ClassNode> jei = name -> cache.computeIfAbsent(name, key -> {
            try {
                return readOptionalClass(archive, key.replace('.', '/') + ".class");
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
        var manager = jei.apply("mezz.jei.library.recipes.RecipeManagerInternal");
        check(RecipeTraceContract.entry(manager), "recipe entry shape " + argument);
        check(RecipeTraceContract.visibleOrder(jei.apply("mezz.jei.gui.ingredients.IngredientFilter")),
            "visible ordered elements before type filtering " + argument);
        check(RecipeTraceContract.cost("$Layout", jei.apply("mezz.jei.library.util.IngredientSupplierHelper"), true, true),
            "single native layout call " + argument);
        var table = jei.apply("mezz.jei.library.recipes.collect.RecipeIngredientTable");
        var stations = jei.apply("mezz.jei.library.recipes.collect."
            + (argument.endsWith("29.43.0.106.jar") ? "RecipeIngredientRoleMap" : "RecipeMap"));
        check(RecipeTraceContract.station(stations), "category station binding " + argument);
        if (argument.endsWith("15.20.0.116.jar")) {
            check(RecipeTraceContract.legacy(jei), "legacy UID local slots");
            check(!RecipeTraceContract.reader(table, false) && !RecipeTraceContract.reader(table, true),
                "do not bind typed readers to a legacy map");
            var map = jei.apply("mezz.jei.library.recipes.collect.RecipeMap");
            var uid = map.methods.stream().filter(m -> m.name.equals("getIngredientUid")).findFirst().orElseThrow();
            uid.instructions.insert(new org.objectweb.asm.tree.VarInsnNode(Opcodes.ASTORE, 3));
            check(!RecipeTraceContract.legacy(jei), "changed local layout disables the legacy observer");
            return;
        }
        boolean grouped = argument.endsWith("29.43.0.106.jar");
        if (!grouped) {
            check(RecipeTraceContract.vanilla(jei.apply("mezz.jei.library.plugins.vanilla.VanillaPlugin")),
                "vanilla category timing boundaries");
        }
        check(RecipeTraceContract.reader(table, grouped) && !RecipeTraceContract.reader(table, !grouped),
            "select only the matching lookup overload " + argument);
        check(RecipeTraceContract.cost("$Typed", jei.apply("mezz.jei.library.recipes.collect."
            + (grouped ? "RecipeIngredientRoleMap" : "RecipeMap")), true, true), "typed UID writes " + argument);
        if (!grouped) return;
        // Optional fixtures are existing archives. No class initialization or loader is needed.
        for (String variable : List.of("JET_ABI_MC26", "JET_ABI_MEZZ_CONFIG")) {
            String extra = System.getenv(variable);
            if (extra == null || extra.isBlank()) continue;
            try (ZipFile dependency = new ZipFile(extra)) {
                java.util.function.Function<String, ClassNode> resolve = name -> {
                    if (name.startsWith("mezz.jei.")) return jei.apply(name);
                    try {
                        return readOptionalClass(dependency, name.replace('.', '/') + ".class");
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                };
                if (variable.equals("JET_ABI_MC26")) {
                    check(DirectSupplierContract.craft(resolve), "standard crafting extension and display");
                    check(DirectSupplierContract.cooking(resolve), "standard cooking category and fuel");
                    var def = jei.apply("mezz.jei.library.plugins.vanilla.crafting.CraftingCategoryExtension");
                    def.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "setRecipe", "()V", null, null));
                    check(!DirectSupplierContract.craft(resolve), "non-default category extension rejected");
                    def.methods.remove(def.methods.size() - 1);
                } else {
                    check(CategoryVisibilityContract.supports(resolve), "synchronous category enumeration");
                    var config = resolve.apply("net.mezzdev.config.sorting.SortingConfig");
                    check(CategoryVisibilityContract.profile(config), "single sorting snapshot write");
                    var visible = jei.apply("mezz.jei.library.config.RecipeCategorySortingConfig").methods.stream()
                        .filter(m -> m.name.equals("getRecipeCategoryString")).findFirst().orElseThrow();
                    visible.instructions.insert(new InsnNode(Opcodes.NOP));
                    check(!CategoryVisibilityContract.supports(resolve), "unknown category string factory rejected");
                }
            }
        }
    }

    private static void verifyRecipeCollection(ZipFile archive, String argument) throws IOException {
        String builder = "mezz/jei/library/gui/recipes/supplier/builder/";
        boolean roles = RecipeCollectionContract.supportsRoles(
            readOptionalClass(archive, builder + "IngredientSupplierBuilder.class"),
            readOptionalClass(archive, builder + "IngredientSlotBuilder.class"));
        var grid = readOptionalClass(archive, "mezz/jei/library/gui/helpers/CraftingGridHelper.class");
        String variant = RecipeCollectionContract.gridVariant(grid, name -> {
            try {
                return readOptionalClass(archive, name.replace('.', '/') + ".class");
            } catch (IOException error) {
                throw new java.io.UncheckedIOException(error);
            }
        });
        boolean stone = GrindstoneCandidateContract.supports(readOptionalClass(archive,
            "mezz/jei/library/plugins/vanilla/grindstone/GrindstoneRecipeMaker.class"));
        System.out.println("Recipe collection ABI: " + Path.of(argument).getFileName()
            + " grid=" + variant + " roles=" + roles + " grindstone=" + stone);
        boolean legacy = argument.endsWith("15.20.0.116.jar");
        TooltipTemporaryRecipeUidTest.verify(archive, !legacy);
        if (legacy || argument.endsWith("15.74.0.228.jar")) {
            var manager = readOptionalClass(archive, "mezz/jei/library/ingredients/IngredientManager.class");
            var info = readOptionalClass(archive, "mezz/jei/library/ingredients/IngredientInfo.class");
            check(PublicationCallbackContract.orderedTypedView(manager, info) == !legacy, "typed projection " + argument);
            if (!legacy) {
                var projection = info.methods.stream().filter(m -> m.name.equals("getAllIngredients")).findFirst().orElseThrow();
                projection.instructions.insert(new InsnNode(Opcodes.NOP));
                check(!PublicationCallbackContract.orderedTypedView(manager, info), "changed typed projection rejected");
            }
        }
        check((legacy ? "Legacy" : "Modern").equals(variant), "crafting grid " + argument);
        check(roles == !legacy, "role collection " + argument);
        check(stone == argument.endsWith("15.74.0.228.jar"), "grindstone candidates " + argument);
    }

    private static ClassNode readOptionalClass(ZipFile archive, String entryName) throws IOException {
        var entry = archive.getEntry(entryName);
        if (entry == null) {
            return null;
        }
        try (InputStream source = archive.getInputStream(entry)) {
            ClassNode node = new ClassNode();
            new ClassReader(source).accept(node, 0);
            return node;
        }
    }

    private static ClassNode fixture(int prefix, String modeMethod) {
        ClassNode parser = new ClassNode();
        MethodNode constructor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        constructor.instructions.add(new IntInsnNode(Opcodes.BIPUSH, prefix));
        Handle bootstrap = new Handle(Opcodes.H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", "metafactory", "()V", false);
        Handle mode = new Handle(Opcodes.H_INVOKEINTERFACE, "mezz/jei/common/config/IIngredientFilterConfig", modeMethod, "()Ljava/lang/Object;", true);
        constructor.instructions.add(new InvokeDynamicInsnNode("getMode", "()Ljava/lang/Object;", bootstrap, mode));
        parser.methods.add(constructor);
        return parser;
    }

    private static ClassNode configValueFixture(String setting) {
        ClassNode parser = fixture('$', "unused");
        var instructions = parser.methods.get(0).instructions;
        instructions.remove(instructions.getLast());
        instructions.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE, "mezz/jei/common/config/IIngredientFilterConfig",
            setting, "()Lnet/mezzdev/config/api/value/IConfigValue;", true));
        Handle bootstrap = new Handle(Opcodes.H_INVOKESTATIC, "java/lang/invoke/LambdaMetafactory", "metafactory", "()V", false);
        Handle get = new Handle(Opcodes.H_INVOKEINTERFACE, "net/mezzdev/config/api/value/IConfigValue", "get", "()Ljava/lang/Object;", true);
        instructions.add(new InvokeDynamicInsnNode("getMode",
            "(Lnet/mezzdev/config/api/value/IConfigValue;)Lmezz/jei/common/search/PrefixInfo$IModeGetter;", bootstrap, get));
        return parser;
    }

    private static final String DIRECT_FILTER_CONSTRUCTOR = "(Lmezz/jei/gui/filter/IFilterTextSource;"
        + "Lmezz/jei/common/config/IClientConfig;Lmezz/jei/common/config/IIngredientFilterConfig;"
        + "Lmezz/jei/api/runtime/IIngredientManager;Ljava/util/function/Function;Ljava/util/List;"
        + "Lmezz/jei/api/helpers/IModIdHelper;Lmezz/jei/api/runtime/IIngredientVisibility;"
        + "Lmezz/jei/gui/config/IngredientTypeSortingConfig;Lmezz/jei/api/helpers/IColorHelper;"
        + "Lmezz/jei/api/search/ISearchStorageBuilderFactory;Lmezz/jei/common/config/IClientToggleState;)V";
    private static final String DIRECT_SEARCH_CONSTRUCTOR = "(Lmezz/jei/gui/search/ElementPrefixParser;"
        + "Ljava/util/Collection;Lmezz/jei/api/runtime/IIngredientManager;)V";

    /**
     * Which budgeted filter variant a released JEI archive must enable, from the shapes in its bytecode:
     * {@code legacy} (ten-argument constructor), {@code incremental}, {@code factory} or {@code direct}.
     * Unreleased or unknown ranges return {@code null}.
     */
    private static String filterVariant(String argument) {
        var matcher = java.util.regex.Pattern.compile("jei-[0-9.]+-[a-z]+-(\\d+)\\.(\\d+)\\.")
            .matcher(Path.of(argument).getFileName().toString());
        if (!matcher.find()) {
            return null;
        }
        int major = Integer.parseInt(matcher.group(1));
        int minor = Integer.parseInt(matcher.group(2));
        return switch (major) {
            case 15 -> minor >= 73 ? "direct" : minor >= 24 ? "factory" : minor >= 15 && minor <= 21 ? "legacy" : null;
            case 19 -> minor >= 68 ? "direct" : minor >= 42 ? "factory" : minor >= 37 && minor <= 39 ? "incremental"
                : minor >= 13 && minor <= 36 ? "legacy" : null;
            case 29 -> minor >= 51 ? "direct" : minor >= 38 ? "factory" : null;
            default -> null;
        };
    }

    private static void verifyBudgetedFilterVariantContracts() throws IOException {
        String mixins;
        try (InputStream source = TooltipAbiTest.class.getResourceAsStream("/justenoughthreads.mixins.json")) {
            check(source != null, "packaged mixin config");
            mixins = new String(source.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        java.util.Set<String> factory = new java.util.HashSet<>();
        FilterMixinContracts.FACTORY_FILTER_CONSTRUCTORS.forEach(descriptor -> factory.add("<init>" + descriptor));
        java.util.Set<String> incremental = new java.util.HashSet<>();
        FilterMixinContracts.INCREMENTAL_FILTER_CONSTRUCTORS.forEach(descriptor -> incremental.add("<init>" + descriptor));
        verifyInjectorSelectors(mixins, "IngredientFilterFactoryMixin", factory, 3);
        verifyInjectorSelectors(mixins, "IngredientFilterDirectSearchMixin",
            java.util.Set.of("<init>" + DIRECT_FILTER_CONSTRUCTOR), 3);
        verifyConstructorVisibility();
        verifyInjectorSelectors(mixins, "IngredientFilterIncrementalMixin", incremental, 2);
        verifyInjectorSelectors(mixins, "JeiNativeSearchCollectionBuilderMixin",
            java.util.Set.of("<init>" + FilterMixinContracts.DIRECT_SEARCH_CONSTRUCTOR), 1);
        verifyInjectorSelectors(mixins, "JeiNativeSearchableBuilderMixin",
            java.util.Set.of("createSearchable" + FilterMixinContracts.SEARCHABLE_FACTORY_DESCRIPTOR), 1);

        check(FilterMixinContracts.hasIngredientFilterFactoryContract(factoryFilterFixture()), "factory filter fixture");
        check(!FilterMixinContracts.hasIngredientFilterFactoryContract(null), "missing factory filter");
        ClassNode filter = factoryFilterFixture();
        filter.methods.removeIf(method -> method.name.equals("updateHiddenState"));
        check(!FilterMixinContracts.hasIngredientFilterFactoryContract(filter), "factory filter needs JEI's hidden-state rule");
        filter = factoryFilterFixture();
        filterConstructor(filter).instructions.add(factoryCall());
        check(!FilterMixinContracts.hasIngredientFilterFactoryContract(filter), "second factory call rejected");
        filter = factoryFilterFixture();
        filterConstructor(filter).desc = "(Ljava/lang/Object;)V";
        check(!FilterMixinContracts.hasIngredientFilterFactoryContract(filter), "unverified factory constructor rejected");
        filter = factoryFilterFixture();
        filter.methods.stream().filter(method -> method.name.equals("createElementSearch")).findFirst().orElseThrow()
            .access &= ~Opcodes.ACC_STATIC;
        check(!FilterMixinContracts.hasIngredientFilterFactoryContract(filter), "instance factory cannot back a static invoker");
        filter = factoryFilterFixture();
        filter.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "<init>",
            FilterMixinContracts.INCREMENTAL_FILTER_CONSTRUCTORS.iterator().next(), null, null));
        check(!FilterMixinContracts.hasIngredientFilterFactoryContract(filter), "ambiguous filter constructors rejected");
        check(!FilterMixinContracts.hasIngredientFilterIncrementalContract(factoryFilterFixture()), "factory is not incremental");

        check(FilterMixinContracts.hasIngredientFilterIncrementalContract(incrementalFilterFixture()), "incremental filter fixture");
        filter = incrementalFilterFixture();
        filterConstructor(filter).instructions.add(addIngredientCall());
        check(!FilterMixinContracts.hasIngredientFilterIncrementalContract(filter), "second add call rejected");
        filter = incrementalFilterFixture();
        filter.fields.removeIf(field -> field.name.equals("ingredientManager"));
        check(!FilterMixinContracts.hasIngredientFilterIncrementalContract(filter), "incremental filter needs its manager field");
        filter = incrementalFilterFixture();
        filterConstructor(filter).instructions.add(factoryCall());
        check(!FilterMixinContracts.hasIngredientFilterIncrementalContract(filter), "bulk factory call is not incremental");
        check(!FilterMixinContracts.hasIngredientFilterFactoryContract(incrementalFilterFixture()), "incremental is not factory");

        ClassNode search = new ClassNode();
        MethodNode helper = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "createSearchable",
            FilterMixinContracts.SEARCHABLE_FACTORY_DESCRIPTOR, null, null);
        search.methods.add(helper);
        check(!FilterMixinContracts.hasNativeSearchableBuilderContract(search), "helper without builder rejected");
        helper.instructions.add(new MethodInsnNode(Opcodes.INVOKEINTERFACE,
            "mezz/jei/api/search/ISearchStorageBuilder", "build", "()Lmezz/jei/api/search/ISearchStorage;", true));
        check(FilterMixinContracts.hasNativeSearchableBuilderContract(search), "createSearchable builder accepted");
        check(!FilterMixinContracts.hasNativeSearchCollectionBuilderContract(search), "helper is not the constructor variant");
        helper.desc = "(Ljava/util/Collection;)Lmezz/jei/common/search/PrefixedSearchable;";
        check(!FilterMixinContracts.hasNativeSearchableBuilderContract(search), "changed helper descriptor rejected");
    }

    /** The compiled injectors must name exactly the constructors and methods their gate verifies. */
    @SuppressWarnings("unchecked")
    static Map<String, ClassNode> targetCache(JeiOptMixinPlugin plugin) {
        try {
            var field = JeiOptMixinPlugin.class.getDeclaredField("targetCache");
            field.setAccessible(true);
            return (Map<String, ClassNode>) field.get(plugin);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    private static void verifySelectionCleanup() {
        var plugin = new JeiOptMixinPlugin();
        var cache = targetCache(plugin);
        cache.put("test", new ClassNode());
        cache.put("absent", null);
        plugin.acceptTargets(java.util.Set.of("test"), java.util.Set.of());
        check(cache.isEmpty(), "Mixin selection releases parsed ASM classes and negative lookups");
    }

    private static void verifyConstructorVisibility() {
        ClassNode filter = factoryFilterFixture();
        filter.name = "mezz/jei/gui/ingredients/IngredientFilter";
        var constructor = filter.methods.stream().filter(m -> m.name.equals("<init>")).findFirst().orElseThrow();
        check(!FilterMixinContracts.hasDeferredVisibilityContract(filter), "no visibility loop");
        var call = new MethodInsnNode(Opcodes.INVOKEVIRTUAL, filter.name, "updateHiddenState",
            "(Lmezz/jei/gui/ingredients/IListElement;)Z", false);
        constructor.instructions.add(call);
        var discard = new org.objectweb.asm.tree.InsnNode(Opcodes.POP);
        constructor.instructions.add(discard);
        check(FilterMixinContracts.hasDeferredVisibilityContract(filter), "unused constructor visibility result");
        constructor.instructions.set(discard, new org.objectweb.asm.tree.InsnNode(Opcodes.IRETURN));
        check(!FilterMixinContracts.hasDeferredVisibilityContract(filter), "preserve consumed visibility result");
        constructor.instructions.remove(call);
        constructor.instructions.insert(new org.objectweb.asm.tree.InsnNode(Opcodes.POP));
        constructor.instructions.insert(call);
        check(!FilterMixinContracts.hasDeferredVisibilityContract(filter), "visibility before factory cannot be deferred");
    }

    private static void verifyInjectorSelectors(String mixins, String mixinName, java.util.Set<String> expected,
        int expectedHandlers) throws IOException {
        try (InputStream source = TooltipAbiTest.class.getResourceAsStream("/com/tonywww/jeioptimize/platform/mixin/" + mixinName + ".class")) {
            boolean listed = mixins.contains("\"" + mixinName + "\"");
            check(listed == (source != null), "packaged " + mixinName + " matches the mixin config");
            if (source == null) {
                return;
            }
            ClassNode mixin = new ClassNode();
            new ClassReader(source).accept(mixin, 0);
            int handlers = 0;
            for (MethodNode handler : mixin.methods) {
                if (handler.visibleAnnotations == null) {
                    continue;
                }
                for (var annotation : handler.visibleAnnotations) {
                    if (!annotation.desc.startsWith("Lorg/spongepowered/asm/mixin/injection/")
                        && !annotation.desc.startsWith("Lcom/llamalad7/mixinextras/injector/")) {
                        continue;
                    }
                    int methodIndex = annotation.values == null ? -1 : annotation.values.indexOf("method");
                    if (methodIndex < 0) {
                        continue;
                    }
                    var selectors = new java.util.HashSet<Object>((java.util.List<?>) annotation.values.get(methodIndex + 1));
                    check(selectors.equals(expected), mixinName + "." + handler.name + " targets " + selectors);
                    handlers++;
                }
            }
            check(handlers == expectedHandlers, mixinName + " injector count " + handlers);
        }
    }

    private static ClassNode factoryFilterFixture() {
        ClassNode filter = budgetedFilterFixture();
        filter.methods.add(new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "createElementSearch",
            "(Lmezz/jei/common/config/IClientConfig;Lmezz/jei/gui/search/ElementPrefixParser;Ljava/util/List;"
                + "Lmezz/jei/api/runtime/IIngredientManager;)Lmezz/jei/gui/search/IElementSearch;", null, null));
        MethodNode constructor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>",
            FilterMixinContracts.FACTORY_FILTER_CONSTRUCTORS.iterator().next(), null, null);
        constructor.instructions.add(factoryCall());
        filter.methods.add(constructor);
        return filter;
    }

    private static ClassNode incrementalFilterFixture() {
        ClassNode filter = budgetedFilterFixture();
        filter.methods.add(new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC, "createElementSearch",
            "(Lmezz/jei/common/config/IClientConfig;Lmezz/jei/gui/search/ElementPrefixParser;)"
                + "Lmezz/jei/gui/search/IElementSearch;", null, null));
        filter.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "addIngredient",
            "(Lmezz/jei/gui/ingredients/IListElementInfo;)V", null, null));
        filter.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "ingredientManager",
            "Lmezz/jei/api/runtime/IIngredientManager;", null, null));
        MethodNode constructor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>",
            FilterMixinContracts.INCREMENTAL_FILTER_CONSTRUCTORS.iterator().next(), null, null);
        constructor.instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC, "mezz/jei/gui/ingredients/IngredientFilter",
            "createElementSearch", "(Lmezz/jei/common/config/IClientConfig;Lmezz/jei/gui/search/ElementPrefixParser;)"
                + "Lmezz/jei/gui/search/IElementSearch;", false));
        constructor.instructions.add(addIngredientCall());
        filter.methods.add(constructor);
        return filter;
    }

    private static ClassNode budgetedFilterFixture() {
        ClassNode filter = new ClassNode();
        filter.methods.add(new MethodNode(Opcodes.ACC_PRIVATE, "notifyListenersOfChange", "()V", null, null));
        filter.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "rebuildItemFilter", "()V", null, null));
        filter.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "invalidateCache", "()V", null, null));
        filter.methods.add(new MethodNode(Opcodes.ACC_PRIVATE, "updateHiddenState",
            "(Lmezz/jei/gui/ingredients/IListElement;)Z", null, null));
        filter.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "elementSearch", "Lmezz/jei/gui/search/IElementSearch;", null, null));
        filter.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "elementPrefixParser",
            "Lmezz/jei/gui/search/ElementPrefixParser;", null, null));
        filter.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "clientConfig",
            "Lmezz/jei/common/config/IClientConfig;", null, null));
        return filter;
    }

    private static MethodNode filterConstructor(ClassNode filter) {
        return filter.methods.stream().filter(method -> method.name.equals("<init>")).findFirst().orElseThrow();
    }

    private static MethodInsnNode factoryCall() {
        return new MethodInsnNode(Opcodes.INVOKESTATIC, "mezz/jei/gui/ingredients/IngredientFilter", "createElementSearch",
            "(Lmezz/jei/common/config/IClientConfig;Lmezz/jei/gui/search/ElementPrefixParser;Ljava/util/List;"
                + "Lmezz/jei/api/runtime/IIngredientManager;)Lmezz/jei/gui/search/IElementSearch;", false);
    }

    private static MethodInsnNode addIngredientCall() {
        return new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "mezz/jei/gui/ingredients/IngredientFilter", "addIngredient",
            "(Lmezz/jei/gui/ingredients/IListElementInfo;)V", false);
    }

    private static void verifyDirectSearchContracts() {
        check(FilterMixinContracts.hasDirectSearchFilterContract(directFilterFixture()), "direct ElementSearch filter");
        check(!FilterMixinContracts.hasDirectSearchFilterContract(null), "missing direct filter");
        ClassNode filter = directFilterFixture();
        filter.methods.removeIf(method -> method.name.equals("updateHiddenState"));
        check(!FilterMixinContracts.hasDirectSearchFilterContract(filter), "missing hidden-state rule rejected");
        filter = directFilterFixture();
        filter.fields.get(0).desc = "Ljava/lang/Object;";
        check(!FilterMixinContracts.hasDirectSearchFilterContract(filter), "changed shadow field rejected");
        filter = directFilterFixture();
        directConstructor(filter).instructions.add(new MethodInsnNode(Opcodes.INVOKESTATIC,
            "mezz/jei/gui/ingredients/IngredientFilter", "createElementSearch", "()V", false));
        check(!FilterMixinContracts.hasDirectSearchFilterContract(filter), "factory call belongs to the factory variant");
        filter = directFilterFixture();
        addDirectInstantiation(directConstructor(filter));
        check(!FilterMixinContracts.hasDirectSearchFilterContract(filter), "second instantiation rejected");
        filter = directFilterFixture();
        ((MethodInsnNode) directConstructor(filter).instructions.getLast()).desc = "(Lmezz/jei/gui/search/ElementPrefixParser;)V";
        check(!FilterMixinContracts.hasDirectSearchFilterContract(filter), "changed search constructor rejected");
        filter = directFilterFixture();
        directConstructor(filter).desc = "()V";
        check(!FilterMixinContracts.hasDirectSearchFilterContract(filter), "changed filter constructor rejected");

        check(FilterMixinContracts.hasDirectSearchStorageContract(directSearchFixture(), searchableFixture()), "searchable storages");
        check(!FilterMixinContracts.hasDirectSearchStorageContract(directSearchFixture(), null), "missing searchable rejected");
        ClassNode search = directSearchFixture();
        search.fields.clear();
        check(!FilterMixinContracts.hasDirectSearchStorageContract(search, searchableFixture()), "missing searchables map rejected");
        search = directSearchFixture();
        search.methods.removeIf(method -> method.name.equals("add"));
        check(!FilterMixinContracts.hasDirectSearchStorageContract(search, searchableFixture()), "missing incremental add rejected");
        search = directSearchFixture();
        search.methods.removeIf(method -> method.name.equals("<init>"));
        check(!FilterMixinContracts.hasDirectSearchStorageContract(search, searchableFixture()), "missing fallback constructor rejected");
        ClassNode searchable = searchableFixture();
        searchable.methods.get(0).desc = "()Ljava/lang/Object;";
        check(!FilterMixinContracts.hasDirectSearchStorageContract(directSearchFixture(), searchable), "changed storage getter rejected");
    }

    private static ClassNode directFilterFixture() {
        ClassNode filter = new ClassNode();
        filter.name = "mezz/jei/gui/ingredients/IngredientFilter";
        filter.fields.add(new FieldNode(Opcodes.ACC_PRIVATE, "elementSearch", "Lmezz/jei/gui/search/IElementSearch;", null, null));
        filter.methods.add(new MethodNode(Opcodes.ACC_PRIVATE, "notifyListenersOfChange", "()V", null, null));
        filter.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "rebuildItemFilter", "()V", null, null));
        filter.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "invalidateCache", "()V", null, null));
        filter.methods.add(new MethodNode(Opcodes.ACC_PRIVATE, "updateHiddenState",
            "(Lmezz/jei/gui/ingredients/IListElement;)Z", null, null));
        MethodNode constructor = new MethodNode(Opcodes.ACC_PUBLIC, "<init>", DIRECT_FILTER_CONSTRUCTOR, null, null);
        addDirectInstantiation(constructor);
        filter.methods.add(constructor);
        return filter;
    }

    private static MethodNode directConstructor(ClassNode filter) {
        return filter.methods.stream().filter(method -> method.name.equals("<init>")).findFirst().orElseThrow();
    }

    private static void addDirectInstantiation(MethodNode constructor) {
        constructor.instructions.add(new TypeInsnNode(Opcodes.NEW, "mezz/jei/gui/search/ElementSearch"));
        constructor.instructions.add(new MethodInsnNode(Opcodes.INVOKESPECIAL, "mezz/jei/gui/search/ElementSearch",
            "<init>", DIRECT_SEARCH_CONSTRUCTOR, false));
    }

    private static ClassNode directSearchFixture() {
        ClassNode search = new ClassNode();
        search.name = "mezz/jei/gui/search/ElementSearch";
        search.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_FINAL, "prefixedSearchables", "Ljava/util/Map;", null, null));
        search.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "<init>", DIRECT_SEARCH_CONSTRUCTOR, null, null));
        search.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "add",
            "(Lmezz/jei/gui/ingredients/IListElementInfo;Lmezz/jei/api/runtime/IIngredientManager;)V", null, null));
        return search;
    }

    private static ClassNode searchableFixture() {
        ClassNode searchable = new ClassNode();
        searchable.name = "mezz/jei/common/search/PrefixedSearchable";
        searchable.methods.add(new MethodNode(Opcodes.ACC_PUBLIC, "getSearchStorage",
            "()Lmezz/jei/api/search/ISearchStorage;", null, null));
        return searchable;
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}

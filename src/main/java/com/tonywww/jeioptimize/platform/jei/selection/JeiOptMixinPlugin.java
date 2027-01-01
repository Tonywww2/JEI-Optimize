package com.tonywww.jeioptimize.platform.jei.selection;

import com.tonywww.jeioptimize.core.ModInfo;
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState.Publication;
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState.Startup;
import com.tonywww.jeioptimize.core.capability.JeiOptCompatibilityState;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.IClassBytecodeProvider;
import org.spongepowered.asm.service.MixinService;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.tonywww.jeioptimize.platform.jei.selection.FilterMixinContracts.*;
import static com.tonywww.jeioptimize.platform.jei.selection.MixinFeatureGroups.*;
import static com.tonywww.jeioptimize.platform.jei.selection.MixinRequirements.*;

/**
 * Skips a mixin when the JEI member it patches is missing or has a different descriptor, so a JEI
 * update switches the affected optimization off instead of crashing the game.
 *
 * <p>Mixin treats a callback descriptor mismatch or a missing {@code @Shadow} member as a fatal
 * error that {@code require = 0} does not suppress, so the check has to run before the mixin is
 * applied. Everything not listed here is left to Mixin's own (now non-fatal) target resolution.
 */
public final class JeiOptMixinPlugin implements IMixinConfigPlugin {
    private static final Logger LOGGER = LogManager.getLogger(ModInfo.MOD_ID);

    private static final String LEGACY_FILTER_MIXIN = MIXIN_PACKAGE + "IngredientFilterMixin";
    private static final Set<String> SEARCH_WRITERS = Set.of(
        LEGACY_FILTER_MIXIN, MIXIN_PACKAGE + "IngredientFilterModernMixin",
        INCREMENTAL_FILTER_MIXIN, FACTORY_FILTER_MIXIN, DIRECT_SEARCH_FILTER_MIXIN,
        DIRECT_SEARCH_ACCESSOR, NATIVE_COLLECTION_BUILDER_MIXIN, NATIVE_SEARCHABLE_BUILDER_MIXIN,
        MIXIN_PACKAGE + "JeiNativeSearchBuilderMixin", MIXIN_PACKAGE + "ListElementInfoTooltipCaptureMixin",
        MIXIN_PACKAGE + "accessor.ElementSearchTooltipAccessor"
    );

    private final Map<String, ClassNode> targetCache = new HashMap<>();
    private final Map<AtomicFeature, Boolean> atomicFeatureCompatibility = new HashMap<>();
    private Startup startup;
    private Boolean sophisticatedShulkerCompatibility;
    private boolean loggedMissingGuiRenderGuard;

    /** One of these covers each JEI generation, so the one that does not match is not a problem. */
    private static final Set<String> VARIANTS = Set.of(
        MIXIN_PACKAGE + "AnvilRecipeControlMixin",
        MIXIN_PACKAGE + "AnvilRecipeControlModernMixin",
        LEGACY_FILTER_MIXIN,
        MIXIN_PACKAGE + "IngredientFilterModernMixin",
        BREWING_INDEX_FORGE_MIXIN,
        BREWING_INDEX_NEO_MIXIN,
        LEGACY_RECIPE_LAYOUT_MIXIN,
        FORGE_ANVIL_BATCH_MIXIN,
        FORGE_GRINDSTONE_BATCH_MIXIN,
        MENU_COMBINER_GUARD_MIXIN,
        MENU_GRINDSTONE_GUARD_MIXIN,
        MIXIN_PACKAGE + "JeiGuiBackgroundRenderGuardLegacyMixin",
        MIXIN_PACKAGE + "JeiGuiBackgroundRenderGuardModernMixin"
    );

    private static final Set<String> OPTIONAL_MIXINS = Set.of(
        MIXIN_PACKAGE + "compat.celestialforge.CelestialForgeReinforceRecipeMixin",
        EMBERS_CATEGORY_MIXIN,
        EMBERS_PLUGIN_MIXIN,
        MIXIN_PACKAGE + "compat.generatorgalore.GeneratorGaloreJeiPluginMixin",
        MIXIN_PACKAGE + "compat.ironfurnaces.IronFurnacesGeneratorCategoryMixin",
        MIXIN_PACKAGE + "compat.ironfurnaces.IronFurnacesJeiPluginMixin",
        MIXIN_PACKAGE + "compat.irons.IronsSpellsArcaneAnvilMakerMixin",
        MIXIN_PACKAGE + "compat.irons.IronsSpellsArcaneAnvilRecipeMixin",
        JEED_EFFECT_CLICK_MIXIN,
        GTCEU_RECIPE_REGISTRATION_MIXIN,
        MINECOLONIES_JEI_PLUGIN_MIXIN,
        MINECOLONIES_EQUIPMENT_TYPE_MIXIN,
        MINECOLONIES_TWEAKS_EXTENSION_MIXIN,
        MINECOLONIES_TWEAKS_TAGS_MIXIN,
        MIXIN_PACKAGE + "compat.mekanism.MekanismRecipeRegistryHelperMixin",
        MIXIN_PACKAGE + "compat.productivetrees.ProductiveTreesLogStrippingCategoryMixin",
        MIXIN_PACKAGE + "compat.sfm.SfmFallingAnvilCategoryMixin",
        STORAGE_IN_MOTION_SUBTYPE_MIXIN,
        THERMAL_EXPANSION_PLUGIN_MIXIN,
        MIXIN_PACKAGE + "compat.tconstruct.TinkersJeiPluginMixin",
        MIXIN_PACKAGE + "compat.ultimatecar.UltimateCarRecipeBuilderMixin",
        MIXIN_PACKAGE + "compat.ultimatecar.UltimateCarRecipeCategoryMixin"
    );

    private boolean mixinHostLoaded;

    @Override
    public void onLoad(String mixinPackage) {
        mixinHostLoaded = true;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if ((MIXIN_PACKAGE + "ClientTickHookMixin").equals(mixinClassName) && Boolean.getBoolean("jet.benchmark")) {
            return true;
        }
        if ((MIXIN_PACKAGE + "TooltipBenchmarkOverlayMixin").equals(mixinClassName)) {
            ClassNode overlay = readTarget(targetClassName);
            String descriptor = "(Lnet/minecraft/client/Minecraft;Lnet/minecraft/client/gui/GuiGraphics;IIF)V";
            return Boolean.getBoolean("jet.benchmark") && overlay != null
                && (Requirement.method("", "drawScreen", descriptor).isPresentIn(overlay)
                    || Requirement.method("", "drawForeground", descriptor).isPresentIn(overlay));
        }
        if (!EarlyMixinConfig.get("general.enabled", true)) {
            // The off baseline needs the same pre-interception clock. The driver leaves startup synchronous.
            return STARTER_MIXIN.equals(mixinClassName) && Boolean.getBoolean("jet.benchmark")
                && Boolean.getBoolean("jet.benchmark.profile") && startupContract().lifecycle();
        }
        if (mixinClassName.startsWith(MIXIN_PACKAGE + "CategoryVisibilityMixin$")) {
            //? if >=26.1 {
            /*boolean profile = Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile");
            if (mixinClassName.endsWith("$Identity")) {
                return profile && Boolean.getBoolean("jet.benchmark.traceStages") && CategoryVisibilityContract.supports(this::readTarget)
                    && CategoryVisibilityContract.categoryIdentity(readTarget(targetClassName));
            }
            if (mixinClassName.endsWith("$Decision")) {
                return profile && Boolean.getBoolean("jet.benchmark.traceStages") && CategoryVisibilityContract.supports(this::readTarget);
            }
            if (mixinClassName.endsWith("$Profile")) {
                return profile && CategoryVisibilityContract.profile(readTarget(targetClassName));
            }
            return (profile || Boolean.getBoolean("jet.experimentalCategoryNames") && !Boolean.getBoolean("jet.disableNextGeneration")
                && !Boolean.getBoolean("jet.disableCategoryNames")) && CategoryVisibilityContract.supports(this::readTarget);
            *///?} else {
            return false;
            //?}
        }
        if (mixinClassName.startsWith(MIXIN_PACKAGE + "RecipeTraceMixin$")) {
            //? if forge {
            return Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile")
                && Boolean.getBoolean("jet.benchmark.traceStages") && RecipeTraceContract.legacy(this::readTarget);
            //?} else {
            /*return false;
            *///?}
        }
        if (mixinClassName.startsWith(MIXIN_PACKAGE + "TooltipCostMixin$")) {
            if (!Boolean.getBoolean("jet.benchmark") || !Boolean.getBoolean("jet.benchmark.profile")
                || !Boolean.getBoolean("jet.benchmark.detail")) return false;
            if (mixinClassName.endsWith("$Vanilla")) {
                //? if forge || >=26.1 {
                return true;
                //?} else {
                /*return false;
                *///?}
            }
            if (mixinClassName.endsWith("$Components")) {
                //? if >=26.1 {
                /*return true;
                *///?} else {
                return false;
                //?}
            }
            ClassNode source = readTarget(targetClassName);
            if (source == null) return false;
            if (mixinClassName.endsWith("$Listeners")) {
                return source.methods.stream().filter(m -> m.name.equals("onItemTooltip")).count() == 1
                    && source.methods.stream().anyMatch(m -> m.name.equals("onItemTooltip")
                        && (m.access & org.objectweb.asm.Opcodes.ACC_STATIC) != 0 && m.desc.endsWith("/ItemTooltipEvent;"));
            }
            if (mixinClassName.endsWith("$Storage")) return true;
            return source.methods.stream().anyMatch(m -> m.name.equals("getStrings")
                && (mixinClassName.endsWith("$LegacyText") ? m.desc.equals("()Ljava/util/Set;")
                    : m.desc.equals("(Ljava/util/List;)Ljava/util/Set;") && (m.access & org.objectweb.asm.Opcodes.ACC_STATIC) != 0));
        }
        if ((MIXIN_PACKAGE + "RecipeEntryMixin").equals(mixinClassName)) {
            return Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile")
                && (Boolean.getBoolean("jet.benchmark.traceStages") || Boolean.getBoolean("jet.benchmark.detail"))
                && RecipeTraceContract.entry(readTarget(targetClassName));
        }
        if (mixinClassName.startsWith(MIXIN_PACKAGE + "RecipeCostMixin$")) {
            boolean trace = Boolean.getBoolean("jet.benchmark.traceStages");
            boolean detail = Boolean.getBoolean("jet.benchmark.detail");
            return Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile")
                && (trace || detail) && RecipeTraceContract.cost(mixinClassName, readTarget(targetClassName), trace, detail);
        }
        if (mixinClassName.startsWith(MIXIN_PACKAGE + "DirectSupplierMixin$")) {
            //? if >=26.1 {
            /*boolean compare = Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile")
                && (Boolean.getBoolean("jet.benchmark.detail") || Boolean.getBoolean("jet.benchmark.traceStages"));
            boolean experiment = Boolean.getBoolean("jet.experimentalDirectSuppliers") && !Boolean.getBoolean("jet.disableNextGeneration");
            if (!compare && !experiment) return false;
            boolean craft = mixinClassName.endsWith("$ShapelessInputs") || mixinClassName.endsWith("$Crafting");
            boolean supported = craft ? DirectSupplierContract.craft(this::readTarget) : DirectSupplierContract.cooking(this::readTarget);
            if (compare || !supported) LOGGER.info("JET direct supplier contract {} available={} requested={}",
                craft ? "crafting" : "cooking", supported, experiment);
            return supported;
            *///?} else {
            return false;
            //?}
        }
        if ((MIXIN_PACKAGE + "RecipeVisibilityTraceMixin").equals(mixinClassName)) {
            if (!Boolean.getBoolean("jet.benchmark") || !Boolean.getBoolean("jet.benchmark.profile")
                || !Boolean.getBoolean("jet.benchmark.traceStages")) return false;
            ClassNode node = readTarget(targetClassName);
            //? if >=26.1 {
            /*String type = "(Lmezz/jei/api/recipe/types/IRecipeType;";
            *///?} else {
            String type = "(Lmezz/jei/api/recipe/RecipeType;";
            //?}
            return node != null && java.util.List.of("hideRecipes", "unhideRecipes", "hideRecipeCategory", "unhideRecipeCategory")
                .stream().allMatch(name -> node.methods.stream().anyMatch(m -> m.name.equals(name)
                    && m.desc.equals(type + (name.endsWith("Recipes") ? "Ljava/util/Collection;)V" : ")V"))));
        }
        if (mixinClassName.endsWith("ProviderProfileMixin")) {
            if (!Boolean.getBoolean("jet.benchmark") || !Boolean.getBoolean("jet.benchmark.profile")
                || !Boolean.getBoolean("jet.benchmark.detail")) return false;
            return RecipeTraceContract.provider(readTarget(targetClassName));
        }
        if ((MIXIN_PACKAGE + "VanillaCategoryProfileMixin").equals(mixinClassName)) {
            return Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile")
                && Boolean.getBoolean("jet.benchmark.detail") && RecipeTraceContract.vanilla(readTarget(targetClassName));
        }
        if ((MIXIN_PACKAGE + "compat.jeienchants.EnchantExpansionProfileMixin").equals(mixinClassName)) {
            //? if forge {
            if (!Boolean.getBoolean("jet.benchmark") || !Boolean.getBoolean("jet.benchmark.profile")
                || !Boolean.getBoolean("jet.benchmark.detail")) return false;
            var node = readTarget(targetClassName);
            return node != null && java.util.List.of("getAllEnchantedBooks", "getCanEnchantItem", "getUnCompatibleEnchantBook")
                .stream().allMatch(name -> node.methods.stream().anyMatch(m -> name.equals(m.name)
                    && (m.access & Opcodes.ACC_STATIC) != 0
                    && m.desc.equals("(Lnet/minecraft/world/item/enchantment/Enchantment;)Ljava/util/List;")));
            //?} else {
            /*return false;
            *///?}
        }
        if ((MIXIN_PACKAGE + "VisibleOrderTraceMixin").equals(mixinClassName)) {
            return Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile")
                && Boolean.getBoolean("jet.benchmark.traceStages") && RecipeTraceContract.visibleOrder(readTarget(targetClassName));
        }
        if ((MIXIN_PACKAGE + "RecipeStationTraceMixin").equals(mixinClassName)) {
            return Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile")
                && Boolean.getBoolean("jet.benchmark.traceStages") && RecipeTraceContract.station(readTarget(targetClassName));
        }
        if ((MIXIN_PACKAGE + "CategoryDispatchMixin").equals(mixinClassName)) {
            return !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableCategoryDispatch")
                && !Boolean.getBoolean("jet.disableBudgetedPublication") && EarlyMixinConfig.get("async.budgetedPublication", true)
                && startupContract().supported()
                && PluginStageContract.categories(readTarget(targetClassName), readTarget(StartupMixinContracts.CALLER));
        }
        if (mixinClassName.startsWith(MIXIN_PACKAGE + "CraftingInputSlotsMixin$")) {
            return !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableCraftingInputSlots")
                && mixinClassName.equals(MIXIN_PACKAGE + "CraftingInputSlotsMixin$"
                    + RecipeCollectionContract.gridVariant(readTarget(targetClassName), this::readTarget));
        }
        if (mixinClassName.startsWith(MIXIN_PACKAGE + "TemporaryRecipeUidsMixin$")) {
            return !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableTemporaryRecipeUids")
                && (!mixinClassName.endsWith("$Bucket") || Boolean.getBoolean("jet.reuseBooleanRecipeBuckets"))
                && TemporaryRecipeUidContract.supports(this::readTarget);
        }
        if ((MIXIN_PACKAGE + "RoleIngredientCollectionMixin").equals(mixinClassName)) {
            return !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableRoleCollection")
                && RecipeCollectionContract.supportsRoles(readTarget(targetClassName),
                    readTarget("mezz.jei.library.gui.recipes.supplier.builder.IngredientSlotBuilder"));
        }
        if ((MIXIN_PACKAGE + "GrindstoneCandidatesMixin").equals(mixinClassName)
            || (MIXIN_PACKAGE + "GrindstoneStackProbeMixin").equals(mixinClassName)) {
            //? if forge {
            return !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableGrindstoneCandidates")
                && EarlyMixinConfig.get("jeiContent.optimizeGrindstoneRepresentatives", true)
                && (mixinClassName.endsWith("StackProbeMixin") || GrindstoneCandidateContract.supports(readTarget(targetClassName)));
            //?} else {
            /*return false;
            *///?}
        }
        if ((MIXIN_PACKAGE + "compat.slashblade.SendimsRuntimeMixin").equals(mixinClassName)) {
            //? if forge {
            boolean supported = !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableSendimsCandidates")
                && PublicationCallbackContract.sendims(readTarget(targetClassName)) && orderedItemView();
            if (supported) JeiOptCompatibilityState.registerCandidateConsumer();
            return supported;
            //?} else {
            /*return false;
            *///?}
        }
        if ((MIXIN_PACKAGE + "compat.nuclearcraft.IsotopeRuntimeMixin").equals(mixinClassName)) {
            //? if forge {
            return !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableIsotopeNames")
                && PublicationCallbackContract.nuclearCraft(readTarget(targetClassName));
            //?} else {
            /*return false;
            *///?}
        }
        if ((MIXIN_PACKAGE + "compat.kubejs.PartialNbtItemsMixin").equals(mixinClassName)) {
            //? if forge {
            return !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableKubeJsHideIndex")
                && !Boolean.getBoolean("jet.disablePartialNbtCandidates") && EarlyMixinConfig.get("syncOptimizations.kubeJsHideIndex", true)
                && PublicationCallbackContract.partialNbt(readTarget(targetClassName));
            //?} else {
            /*return false;
            *///?}
        }
        if ((MIXIN_PACKAGE + "JecSearchStorageMixin").equals(mixinClassName)) {
            //? if forge {
            return Boolean.getBoolean("jet.experimentalJecIndex") && !Boolean.getBoolean("jet.disableNextGeneration")
                && JecIndexContract.supports(readTarget(targetClassName), this::readTarget);
            //?} else {
            /*return false;
            *///?}
        }
        if ((MIXIN_PACKAGE + "compat.kubejs.KubeJsRegexProfileMixin").equals(mixinClassName)) {
            //? if >=26.1 {
            /*return Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile")
                && PublicationCallbackContract.regexHolderSet(readTarget(targetClassName))
                && com.tonywww.jeioptimize.platform.compat.kubejs.KubeJsHideContract.matchesRegexLookup(readTarget(targetClassName));
            *///?} else {
            return false;
            //?}
        }
        if ((MIXIN_PACKAGE + "compat.kubejs.RegexLookupMixin").equals(mixinClassName)) {
            //? if >=26.1 {
            /*return !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableKubeJsHideIndex")
                && !Boolean.getBoolean("jet.disableRegexCandidates") && !Boolean.getBoolean("jet.disableRegexLookup")
                && EarlyMixinConfig.get("syncOptimizations.kubeJsHideIndex", true)
                && PublicationCallbackContract.regexHolderSet(readTarget(targetClassName))
                && com.tonywww.jeioptimize.platform.compat.kubejs.KubeJsHideContract.matchesRegexLookup(readTarget(targetClassName));
            *///?} else {
            return false;
            //?}
        }
        if ((MIXIN_PACKAGE + "compat.kubejs.RegexHolderSetMixin").equals(mixinClassName)) {
            //? if >=26.1 {
            /*return !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableKubeJsHideIndex")
                && !Boolean.getBoolean("jet.disableRegexCandidates") && EarlyMixinConfig.get("syncOptimizations.kubeJsHideIndex", true)
                && PublicationCallbackContract.regexHolderSet(readTarget(targetClassName));
            *///?} else {
            return false;
            //?}
        }
        if ((MIXIN_PACKAGE + "RuntimePluginSliceMixin").equals(mixinClassName)) {
            return !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableBudgetedPublication")
                && EarlyMixinConfig.get("async.budgetedPublication", true)
                && StartupMixinContracts.hasDispatchIterator(readTarget(targetClassName));
        }
        if ((MIXIN_PACKAGE + "InitialIngredientOrderMixin").equals(mixinClassName)) {
            var filter = readTarget(targetClassName);
            return !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableBackgroundSort")
                && EarlyMixinConfig.get("async.backgroundSort", true) && filter != null
                && Requirement.field("", "elementSearch", "Lmezz/jei/gui/search/IElementSearch;").isPresentIn(filter)
                && OverlapContract.canReadQuery(filter);
        }
        if (mixinClassName.startsWith(MIXIN_PACKAGE + "OverlappedTextMixin$")) {
            if (Boolean.getBoolean("jet.disableNextGeneration") || Boolean.getBoolean("jet.disableOverlappedExtraction")
                || !EarlyMixinConfig.get("async.overlappedExtraction", true)) {
                return false;
            }
            var parser = readTarget("mezz.jei.gui.search.ElementPrefixParser");
            var info = readTarget("mezz.jei.gui.ingredients.ListElementInfo");
            boolean supported = OverlapContract.supports(parser, info);
            JeiOptCompatibilityState.setOverlappedTextSupported(supported);
            if (mixinClassName.endsWith("$Words")) {
                return supported && SearchWordContract.supports(info);
            }
            if (mixinClassName.endsWith("$DisplayNames")) {
                return supported && OverlapContract.supportsDisplayNames(readTarget(targetClassName));
            }
            return supported && (!mixinClassName.endsWith("Names") || OverlapContract.supportsNames(parser, info));
        }
        if ((MIXIN_PACKAGE + "compat.create.CreateRecipeExclusionMixin").equals(mixinClassName)) {
            return !Boolean.getBoolean("jet.disableCreateExclusionIndex")
                // Item replacements can make a vanilla Ingredient match a different item.
                && readTarget("com.mafuyu404.oneenoughitem.init.ItemReplacementCache") == null
                && CreateExclusionContract.supports(readTarget(targetClassName),
                    readTarget("com.simibubi.create.compat.jei.CreateJEI"));
        }
        if ((MIXIN_PACKAGE + "compat.kubejs.KubeJsRemoveEntriesProfileMixin").equals(mixinClassName)) {
            //? if >=26.1 {
            /*return Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile")
                && com.tonywww.jeioptimize.platform.compat.kubejs.KubeJsHideContract.matchesRemoveEntries(readTarget(targetClassName));
            *///?} else {
            return false;
            //?}
        }
        if ((MIXIN_PACKAGE + "compat.kubejs.KubeJsRemoveRecipesProfileMixin").equals(mixinClassName)) {
            //? if >=26.1 {
            /*return Boolean.getBoolean("jet.benchmark") && Boolean.getBoolean("jet.benchmark.profile")
                && com.tonywww.jeioptimize.platform.compat.kubejs.KubeJsHideContract.matchesRemoveRecipes(readTarget(targetClassName));
            *///?} else {
            return false;
            //?}
        }
        if ((MIXIN_PACKAGE + "compat.kubejs.KubeJsRemoveEntriesMixin").equals(mixinClassName)) {
            //? if >=26.1 {
            /*return !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableKubeJsHideIndex")
                && EarlyMixinConfig.get("syncOptimizations.kubeJsHideIndex", true)
                && com.tonywww.jeioptimize.platform.compat.kubejs.KubeJsHideContract.matchesRemoveEntries(readTarget(targetClassName));
            *///?} else {
            return false;
            //?}
        }
        if ((MIXIN_PACKAGE + "compat.kubejs.KubeJsHideItemsMixin").equals(mixinClassName)) {
            //? if forge {
            boolean supported = !Boolean.getBoolean("jet.disableNextGeneration") && !Boolean.getBoolean("jet.disableKubeJsHideIndex")
                && EarlyMixinConfig.get("syncOptimizations.kubeJsHideIndex", true)
                && com.tonywww.jeioptimize.platform.compat.kubejs.KubeJsHideContract.matches(readTarget(targetClassName));
            if (supported && orderedItemView()) JeiOptCompatibilityState.registerCandidateConsumer();
            return supported;
            //?} else {
            /*return false;
            *///?}
        }
        if (mixinClassName.startsWith(MIXIN_PACKAGE + "SharedRecipeIndexMixin$")) {
            if (Boolean.getBoolean("jet.disableSharedRecipeIndex")
                || !EarlyMixinConfig.get("syncOptimizations.sharedRecipeIndex", true)) {
                return false;
            }
            String variant = RecipeIndexContract.select(readTarget(targetClassName),
                readTarget("mezz.jei.library.recipes.collect.IngredientUidIndex"));
            return !variant.isEmpty() && mixinClassName.equals(MIXIN_PACKAGE + "SharedRecipeIndexMixin$" + variant);
        }
        if ((MIXIN_PACKAGE + "compat.configured.ConfiguredJeiProviderMixin").equals(mixinClassName)) {
            //? if forge {
            return IntegrationContracts.configuredJeiFiles(readTarget(targetClassName),
                readTarget("mezz.jei.common.config.ConfigManagerAdapter$ConfigFile"));
            //?} else {
            /*return false;
            *///?}
        }
        if ((MIXIN_PACKAGE + "compat.mezzconfig.ConfigPathReservationsMixin").equals(mixinClassName)) {
            return !Boolean.getBoolean("jet.disableIndexPathReuse") && hasReservationNormalization(readTarget(targetClassName));
        }
        if ((MIXIN_PACKAGE + "compat.mezzconfig.ConfigDescriptionMixin").equals(mixinClassName)) {
            return !Boolean.getBoolean("jet.disableSchemaDescriptionReuse")
                && IntegrationContracts.schemaDescription(readTarget(targetClassName));
        }
        if ((MIXIN_PACKAGE + "compat.placebo.CachedObjectMixin").equals(mixinClassName)) {
            //? if >=26.1 {
            /*return !Boolean.getBoolean("jet.disablePlaceboComponentHash")
                && IntegrationContracts.componentHash(readTarget(targetClassName));
            *///?} else {
            return false;
            //?}
        }
        if ((MIXIN_PACKAGE + "IngredientSortKeysMixin").equals(mixinClassName)) {
            return Boolean.getBoolean("jet.integerSortKeys") && hasTextSortingConfig(readTarget(targetClassName),
                readTarget("mezz.jei.common.config.IClientConfig"), readTarget("mezz.jei.common.config.sorting.MappedSortingConfig"));
        }
        if ((MIXIN_PACKAGE + "TooltipTextStorageMixin").equals(mixinClassName)) {
            ClassNode parser = JeiOptCompatibilityState.shareTooltipTexts()
                && hasTextStorage(readTarget(targetClassName), readTarget("mezz.jei.core.search.ISearchStorage"))
                ? readTarget("mezz.jei.gui.search.ElementPrefixParser") : null;
            return parser != null && shareTextPrefix(parser);
        }
        if ((MIXIN_PACKAGE + "TooltipTextBuilderMixin").equals(mixinClassName)) {
            ClassNode parser = JeiOptCompatibilityState.shareTooltipTexts()
                && hasTextStorageBuilder(readTarget(targetClassName), readTarget("mezz.jei.api.search.ISearchStorage"))
                ? readTarget("mezz.jei.gui.search.ElementPrefixParser") : null;
            return parser != null && shareTextPrefix(parser);
        }
        if (mixinClassName.equals(MIXIN_PACKAGE + "accessor.JeiRuntimeAccessor")) {
            return hasRuntimeAccessContract(readTarget(targetClassName));
        }
        if (GUI_RENDER_GUARD_MIXIN.equals(mixinClassName) || GUI_RENDER_GUARD_MODERN_MIXIN.equals(mixinClassName)) {
            return shouldApplyGuiRenderGuardMixin(mixinClassName);
        }
        if ((mixinClassName.equals(MIXIN_PACKAGE + "JeiGuiBackgroundRenderGuardLegacyMixin")
            || mixinClassName.equals(MIXIN_PACKAGE + "JeiGuiBackgroundRenderGuardModernMixin"))
            && !hasRuntimeAccessContract(readTarget("mezz.jei.common.Internal"))) {
            LOGGER.warn("JEI startup render guard disabled: nullable runtime field ABI is unavailable");
            return false;
        }
        if (mixinClassName.equals(MIXIN_PACKAGE + "JeiGuiRenderGuard26Mixin")) {
            if (!hasRuntimeAccessContract(readTarget("mezz.jei.common.Internal"))) {
                LOGGER.warn("JEI startup render guard disabled: nullable runtime field ABI is unavailable");
                return false;
            }
            ClassNode handler = readTarget(targetClassName);
            return handler != null
                && Requirement.method("", "onGuiInit", "(Lnet/minecraft/client/gui/screens/Screen;)V").isPresentIn(handler)
                && Requirement.method("", "onGuiOpen", "(Lnet/minecraft/client/gui/screens/Screen;)V").isPresentIn(handler)
                && Requirement.method("", "updateForScreenRender", "(Lnet/minecraft/client/gui/screens/Screen;II)V").isPresentIn(handler)
                && Requirement.method("", "drawForScreenBackground", "(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/gui/GuiGraphics;)V").isPresentIn(handler)
                && Requirement.method("", "drawForScreenForeground", "(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/gui/GuiGraphics;II)V").isPresentIn(handler);
        }
        if ((MIXIN_PACKAGE + "JeiRecipeBookmarkIconGuardMixin").equals(mixinClassName)) {
            boolean compatible = hasRuntimeAccessContract(readTarget("mezz.jei.common.Internal"))
                && hasRecipeBookmarkIconContract(readTarget(targetClassName));
            if (!compatible) {
                LOGGER.info("JEI recipe bookmark icon guard disabled: this JEI build has no verified bookmark icon ABI");
            }
            return compatible;
        }
        if ((MIXIN_PACKAGE + "compat.ali.AliGenericUtilsMixin").equals(mixinClassName)) {
            return hasAliManagedWait(readTarget(targetClassName));
        }
        if ((MIXIN_PACKAGE + "compat.sophisticatedstorage.StorageCatalogMixin").equals(mixinClassName)) {
            return !Boolean.getBoolean("jet.disableStorageNamespaceGuard")
                && IntegrationContracts.storageNamespace(readTarget(targetClassName));
        }
        if ((MIXIN_PACKAGE + "compat.minecolonies.MineColoniesJobRegistrationMixin").equals(mixinClassName)
            || (MIXIN_PACKAGE + "compat.minecolonies.MineColoniesJobToolSlotMixin").equals(mixinClassName)) {
            return EarlyMixinConfig.get("syncOptimizations.cacheMineColoniesToolScan", true)
                && !Boolean.getBoolean("jet.disableMineColoniesJobTools")
                && IntegrationContracts.jobTools(readTarget(MINECOLONIES_JEI_PLUGIN_CLASS),
                    readTarget(IntegrationContracts.JOB_CATEGORY))
                && readTarget(MINECOLONIES_TWEAKS_EXTENSION_CLASS) == null
                && readTarget(MINECOLONIES_TWEAKS_TAGS_CLASS) == null;
        }
        if (MINECOLONIES_ATTRIBUTE_MODIFIERS_MIXIN.equals(mixinClassName)) {
            return EarlyMixinConfig.get("syncOptimizations.fixMineColoniesAttributeModifiers", true)
                && hasPluginCallbackRoutingContract(readTarget("mezz.jei.library.load.PluginCaller"))
                && hasMineColoniesAttributeContract(readTarget(targetClassName));
        }
        if ((MIXIN_PACKAGE + "JeiStartupGridRefreshMixin").equals(mixinClassName)) {
            return hasStartupGridRefreshContract(readTarget(targetClassName));
        }
        if ((MIXIN_PACKAGE + "JeiStartupGridRefreshLegacyMixin").equals(mixinClassName)) {
            return hasLegacyStartupGridRefreshContract(readTarget(targetClassName));
        }
        if (SEARCH_WRITERS.contains(mixinClassName)
            && !hasSearchWriteContract(readTarget("mezz.jei.gui.search.IElementSearch"), LEGACY_FILTER_MIXIN.equals(mixinClassName))) {
            if (LEGACY_FILTER_MIXIN.equals(mixinClassName)) {
                ClassNode filter = readTarget(targetClassName);
                if (filter != null && REQUIREMENTS.get(LEGACY_FILTER_MIXIN).isPresentIn(filter)) {
                    LOGGER.info("JEI uses different search insertion methods. Retaining JEI's native ingredient filter.");
                }
            }
            return false;
        }
        if ((MIXIN_PACKAGE + "JeiNativeSearchBuilderMixin").equals(mixinClassName)) {
            ClassNode search = readTarget(targetClassName);
            boolean compatible = hasNativeSearchBuilderContract(search);
            if (!compatible && search != null
                && Requirement.method("", "<init>", "(Lmezz/jei/gui/search/ElementPrefixParser;)V").isPresentIn(search)) {
                LOGGER.info("JEI native bulk builder disabled: ElementSearch has no verified single-argument constructor build call; retaining native storage");
            }
            return compatible;
        }
        if (NATIVE_COLLECTION_BUILDER_MIXIN.equals(mixinClassName)) {
            return hasNativeSearchCollectionBuilderContract(readTarget(targetClassName)) && isFactoryFilterCompatible();
        }
        if (NATIVE_SEARCHABLE_BUILDER_MIXIN.equals(mixinClassName)) {
            return hasNativeSearchableBuilderContract(readTarget(targetClassName)) && isFactoryFilterCompatible();
        }
        if (FACTORY_FILTER_MIXIN.equals(mixinClassName)) {
            boolean compatible = isFactoryFilterCompatible();
            if (compatible) {
                ClassNode search = readTarget("mezz.jei.gui.search.ElementSearch");
                LOGGER.info("JEI budgeted ingredient filter enabled for factory ElementSearch construction; bulk builder deferral: {}",
                    hasNativeSearchCollectionBuilderContract(search) ? "constructor"
                        : hasNativeSearchableBuilderContract(search) ? "createSearchable" : "none");
            }
            return compatible;
        }
        if (INCREMENTAL_FILTER_MIXIN.equals(mixinClassName)) {
            boolean compatible = hasIngredientFilterIncrementalContract(readTarget(targetClassName))
                && hasTooltipLowMemoryContract(readTarget("mezz.jei.common.config.IClientConfig"));
            if (compatible) {
                LOGGER.info("JEI budgeted ingredient filter enabled for incremental ElementSearch construction");
            }
            return compatible;
        }
        if ((MIXIN_PACKAGE + "ListElementInfoTooltipCaptureMixin").equals(mixinClassName)) {
            return shouldApplyTooltipCapture(targetClassName);
        }
        if ((MIXIN_PACKAGE + "TooltipResourceReloadMixin").equals(mixinClassName)) {
            ClassNode reload = readTarget(targetClassName);
            return hasTooltipReloadContract(reload);
        }
        if ((MIXIN_PACKAGE + "accessor.ElementSearchTooltipAccessor").equals(mixinClassName)) {
            ClassNode search = readTarget(targetClassName);
            return EarlyMixinConfig.get("async.tooltipSearchIndex", false) && search != null
                && Requirement.field("", "prefixedSearchables", "Ljava/util/Map;").isPresentIn(search);
        }
        if (DIRECT_SEARCH_FILTER_MIXIN.equals(mixinClassName) || DIRECT_SEARCH_ACCESSOR.equals(mixinClassName)) {
            boolean compatible = hasDirectSearchFilterContract(readTarget("mezz.jei.gui.ingredients.IngredientFilter"))
                && hasDirectSearchStorageContract(readTarget("mezz.jei.gui.search.ElementSearch"),
                    readTarget("mezz.jei.common.search.PrefixedSearchable"));
            if (compatible && DIRECT_SEARCH_FILTER_MIXIN.equals(mixinClassName)) {
                LOGGER.info("JEI budgeted ingredient filter enabled for direct ElementSearch construction");
            }
            return compatible;
        }
        if (LEGACY_FILTER_MIXIN.equals(mixinClassName)
            || (MIXIN_PACKAGE + "IngredientFilterModernMixin").equals(mixinClassName)) {
            ClassNode filter = readTarget(targetClassName);
            if (filter == null || !Requirement.method("", "notifyListenersOfChange", "()V").isPresentIn(filter)
                || !Requirement.method("", "rebuildItemFilter", "()V").isPresentIn(filter)) {
                return false;
            }
        }
        if ((MIXIN_PACKAGE + "IngredientFilterModernMixin").equals(mixinClassName)
            && !hasModernIngredientFilterConstructorContract(readTarget(targetClassName))) {
            ClassNode filter = readTarget(targetClassName);
            if (!hasDirectSearchFilterContract(filter) && !hasIngredientFilterFactoryContract(filter)
                && !hasIngredientFilterIncrementalContract(filter)) {
                LOGGER.info("JEI budgeted ingredient filter disabled: the verified constructor is unavailable; retaining native construction");
            }
            return false;
        }
        if ((MIXIN_PACKAGE + "IngredientFilterModernMixin").equals(mixinClassName)
            && !hasTooltipLowMemoryContract(readTarget("mezz.jei.common.config.IClientConfig"))) {
            LOGGER.info("JEI tooltip index bypass: unrecognized low-memory setting ABI");
            return false;
        }
        if (CLIENT_TASK_PUMP_GUARD_MIXIN.equals(mixinClassName)) {
            return shouldApplyClientTaskPumpGuard(targetClassName);
        }
        // The lifecycle and the plugin wrapper also serve synchronous JEI. Only the complete
        // contract enables background execution, callback redirection and one publication hook.
        switch (mixinClassName) {
            case STARTER_MIXIN: return startupContract().lifecycle();
            case PLUGIN_CALLER_MIXIN: return startupContract().callbackRouting();
            case STARTER_RUNTIME_CALLBACKS_MIXIN: return startupContract().supported();
            case STARTER_PUBLISH_LEGACY_MIXIN: return startupContract().publication() == Publication.LEGACY;
            case STARTER_PUBLISH_MODERN_MIXIN: return startupContract().publication() == Publication.MODERN;
        }
        if (isGrindstoneRepresentativeMixin(mixinClassName)) {
            return shouldApplyGrindstoneRepresentativeMixin(targetClassName, mixinClassName);
        }
        if (RECIPE_MANAGER_SAFE_DIAGNOSTIC_MIXIN.equals(mixinClassName)) {
            ClassNode target = readTarget(targetClassName);
            return target != null && hasUnsafeRecipeDiagnostics(target);
        }
        if (EXTENDABLE_RECIPE_HELPER_MIXIN.equals(mixinClassName)
            || SOPHISTICATED_SHULKER_ACCESSOR_MIXIN.equals(mixinClassName)) {
            return isSophisticatedShulkerCompatible();
        }
        ConfigGate configGate = CONFIG_GATES.get(mixinClassName);
        if (configGate != null && !EarlyMixinConfig.get(configGate.key(), configGate.defaultValue())) {
            LOGGER.debug(
                "JEI Optimize skipped {} because {} is disabled before mixin application.",
                mixinClassName,
                configGate.key()
            );
            return false;
        }
        if (MEKANISM_RECIPE_REGISTRY_MIXIN.equals(mixinClassName)) {
            //? if forge {
            if (readTarget(MEKANISM_LEGACY_JEI_HELPER_CLASS) == null) {
                LOGGER.debug("JEI Optimize skipped Mekanism Nutritional Liquifier compaction: this Mekanism JEI integration is not installed.");
                return false;
            }
            //?} else {
            /*LOGGER.debug("JEI Optimize skipped the Forge Mekanism Nutritional Liquifier variant on NeoForge.");
            return false;
            *///?}
        }
        if (MEKANISM_LIQUIFICATION_MIXIN.equals(mixinClassName)) {
            return shouldApplyMekanismLiquificationMixin();
        }
        if (STORAGE_IN_MOTION_SUBTYPE_MIXIN.equals(mixinClassName)) {
            StorageInMotionSubtypes subtypes =
                classifyStorageInMotionSubtypes(readTarget(STORAGE_IN_MOTION_JEI_PLUGIN_CLASS));
            if (subtypes == StorageInMotionSubtypes.NOT_INSTALLED) {
                LOGGER.debug("JEI Optimize skipped the Storage in Motion subtype guard: Storage in Motion is not installed.");
                return false;
            }
            if (subtypes == StorageInMotionSubtypes.OWN_TABLE) {
                LOGGER.debug(
                    "JEI Optimize skipped the Storage in Motion subtype guard: this release registers its own subtype table.");
                return false;
            }
        }
        AtomicFeature atomicFeature = ATOMIC_FEATURES.get(mixinClassName);
        if (atomicFeature != null
            && !isAtomicFeatureCompatible(atomicFeature, VARIANTS.contains(mixinClassName))) {
            return false;
        }

        if (atomicFeature == MINECOLONIES_TOOL_SCAN_FEATURE
            && MINECOLONIES_LEVEL_RECHECK.countIn(readTarget(MINECOLONIES_EQUIPMENT_TYPE_CLASS)) != 1) {
            // Some releases call their predicate directly in getMiningLevel. Intercepting
            // checkIsEquipment then adds work for every item without ever avoiding a check.
            if (MINECOLONIES_EQUIPMENT_TYPE_MIXIN.equals(mixinClassName)) {
                LOGGER.debug("Skipping MineColonies equipment cache without a single verified mining level recheck.");
                return false;
            }
            return isAtomicFeatureCompatible(MINECOLONIES_TWEAKS_FEATURE, false);
        }

        Requirement requirement = REQUIREMENTS.get(mixinClassName);
        if (requirement == null) {
            return true;
        }

        ClassNode target = readTarget(targetClassName);
        if (target == null) {
            if (OPTIONAL_MIXINS.contains(mixinClassName)) {
                LOGGER.debug(
                    "JEI Optimize skipped optional {} because {} is not installed in this runtime.",
                    mixinClassName, targetClassName);
                return false;
            }
            LOGGER.warn(
                "JEI Optimize could not read {}, so its {} optimization stays off and JEI keeps its normal behavior.",
                targetClassName, requirement.feature());
            return false;
        }
        if (requirement.isPresentIn(target)) {
            if (LEGACY_RECIPE_LAYOUT_MIXIN.equals(mixinClassName)) {
                return hasLegacyLayoutTickContract(readTarget("mezz.jei.gui.recipes.RecipesGui"),
                    readTarget("mezz.jei.gui.recipes.RecipeGuiLayouts"));
            }
            return true;
        }

        if (VARIANTS.contains(mixinClassName)) {
            LOGGER.debug(
                "JEI Optimize skipped {}: this JEI build's {} does not declare {}; another variant should cover it.",
                mixinClassName, targetClassName, requirement.describe());
            return false;
        }

        LOGGER.warn(
            "JEI Optimize turned off its {} optimization: this JEI build's {} no longer declares {}. "
                + "JEI keeps its normal behavior; the mod needs an update for this JEI version.",
            requirement.feature(), targetClassName, requirement.describe());
        return false;
    }

    private static boolean hasReservationNormalization(ClassNode target) {
        if (target == null) {
            return false;
        }
        for (MethodNode method : target.methods) {
            if (method.name.equals("replace") && method.desc.equals("(Ljava/lang/Object;Ljava/lang/String;Ljava/util/Collection;)V")
                && (method.access & Opcodes.ACC_STATIC) == 0) {
                for (AbstractInsnNode instruction : method.instructions) {
                    if (instruction instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEINTERFACE
                        && call.owner.equals("java/nio/file/Path") && call.name.equals("normalize")
                        && call.desc.equals("()Ljava/nio/file/Path;")) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static boolean hasTextSortingConfig(ClassNode sorter, ClassNode clientConfig, ClassNode sorting) {
        return sorter != null && clientConfig != null && sorting != null
            && Requirement.method("", "sortIngredients", "(Lmezz/jei/common/config/IClientConfig;"
                + "Lmezz/jei/gui/config/ModNameSortingConfig;Lmezz/jei/gui/config/IngredientTypeSortingConfig;"
                + "Lmezz/jei/api/runtime/IIngredientManager;Ljava/util/List;)Ljava/util/Comparator;").isPresentIn(sorter)
            && Requirement.method("", "getIngredientSorterStages", "()Ljava/util/List;").isPresentIn(clientConfig)
            && Requirement.method("", "getComparatorFromMappedValues", "(Ljava/util/Collection;)Ljava/util/Comparator;")
                .isPresentIn(sorting);
    }

    private static boolean shareTextPrefix(ClassNode parser) {
        char prefix = detectTooltipPrefix(parser);
        JeiOptCompatibilityState.setSharedTextPrefix(prefix);
        return prefix != 0;
    }

    static boolean hasTextStorage(ClassNode prefixInfo, ClassNode storage) {
        return prefixInfo != null && storage != null && hasOnlySharedMethods(storage)
            && Requirement.method("", "createStorage", "()Lmezz/jei/core/search/ISearchStorage;").isPresentIn(prefixInfo);
    }

    static boolean hasTextStorageBuilder(ClassNode prefixInfo, ClassNode storage) {
        return prefixInfo != null && storage != null && hasOnlySharedMethods(storage)
            && Requirement.method("", "createStorageBuilder", "()Lmezz/jei/api/search/ISearchStorageBuilder;")
                .isPresentIn(prefixInfo);
    }

    /** A storage interface with more to implement than SharedTextStorage does is left alone. */
    private static boolean hasOnlySharedMethods(ClassNode storage) {
        return storage.methods.stream().filter(method -> (method.access & Opcodes.ACC_ABSTRACT) != 0)
                .map(method -> method.name + method.desc).collect(Collectors.toSet()).equals(Set.of(
                    "put(Ljava/lang/String;Ljava/lang/Object;)V", "statistics()Ljava/lang/String;",
                    "getSearchResults(Ljava/lang/String;Ljava/util/function/Consumer;)V",
                    "getAllElements(Ljava/util/function/Consumer;)V"));
    }

    private static boolean hasTooltipGetter(ClassNode target) {
        return Requirement.method("", "getTooltipStrings", "(Lmezz/jei/common/config/IIngredientFilterConfig;"
                + "Lmezz/jei/api/runtime/IIngredientManager;)Ljava/util/Set;").isPresentIn(target);
    }

    private boolean shouldApplyTooltipCapture(String targetClassName) {
        JeiOptCompatibilityState.setTooltipContract((char) 0, false);
        if (!EarlyMixinConfig.get("diagnostics.tooltipSearchMetrics", false) && !EarlyMixinConfig.get("async.tooltipSearchIndex", false)) {
            if (!Boolean.getBoolean("jet.benchmark") || !Boolean.getBoolean("jet.benchmark.profile")) {
                return false;
            }
            // Observation only. This does not grant the shadow index any capabilities.
            ClassNode info = readTarget(targetClassName);
            return info != null && hasTooltipGetter(info);
        }
        ClassNode target = readTarget(targetClassName);
        ClassNode search = readTarget("mezz.jei.gui.search.ElementSearch");
        ClassNode parser = readTarget("mezz.jei.gui.search.ElementPrefixParser");
        if (target == null || search == null || parser == null) {
            return false;
        }
        if (search.methods.stream().anyMatch(method -> method.name.equals("processDeferredTooltips"))
            || search.fields.stream().anyMatch(field -> field.desc.contains("SearchStringCache"))) {
            LOGGER.info("JEI tooltip shadow disabled: JEI-Async owns deferred tooltips");
            return false;
        }
        char prefix = detectTooltipPrefix(parser);
        boolean compatible = prefix != 0
            && hasTooltipSettingsContract(readTarget("mezz.jei.common.config.IIngredientFilterConfig"))
            && hasTooltipGetter(target)
            && Requirement.method("", "getSearchResults", "(Lmezz/jei/gui/search/ElementPrefixParser$TokenInfo;)"
                + "Ljava/util/Set;").isPresentIn(search)
            && Requirement.method("", "parseToken", "(Ljava/lang/String;)Ljava/util/Optional;").isPresentIn(parser);
        if (EarlyMixinConfig.get("async.tooltipSearchIndex", false)) {
            ClassNode reload = readTarget("mezz.jei.gui.startup.ResourceReloadHandler");
            compatible &= hasTooltipReloadContract(reload)
                && Requirement.field("", "prefixedSearchables", "Ljava/util/Map;").isPresentIn(search)
                && Requirement.method("", "add", "(Lmezz/jei/gui/ingredients/IListElementInfo;Lmezz/jei/api/runtime/IIngredientManager;)V").isPresentIn(search)
                && Requirement.method("", "getAllIngredients", "()Ljava/util/Collection;").isPresentIn(search);
        }
        if (!compatible) {
            LOGGER.warn("JEI tooltip shadow disabled: unrecognized getter/parser/query ABI");
            return false;
        }
        boolean trimStrings = search.methods.stream().anyMatch(method -> method.name.equals("putIfNotBlank"));
        JeiOptCompatibilityState.setTooltipContract(prefix, trimStrings);
        LOGGER.info("JEI tooltip shadow ABI selected: prefix={}, trimStrings={}", prefix, trimStrings);
        return true;
    }

    static boolean hasRuntimeAccessContract(ClassNode internal) {
        return internal != null && internal.fields.stream().anyMatch(field ->
            field.name.equals("jeiRuntime") && field.desc.equals("Lmezz/jei/api/runtime/IJeiRuntime;")
                && (field.access & Opcodes.ACC_STATIC) != 0);
    }

    /**
     * JEI 15.x / 19.27 screen-post ABI. Every listed method is a live overlay-layout entry point
     * on those builds; {@code updateForScreenRender} is injected only when present.
     */
    static boolean hasLegacyGuiRenderGuardContract(ClassNode handler) {
        return handler != null
            && Requirement.method("", "onDrawScreenPost",
                "(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/gui/GuiGraphics;II)V")
                .isPresentIn(handler)
            && Requirement.method("", "onGuiInit",
                "(Lnet/minecraft/client/gui/screens/Screen;)V").isPresentIn(handler)
            && Requirement.method("", "onGuiOpen",
                "(Lnet/minecraft/client/gui/screens/Screen;)V").isPresentIn(handler);
    }

    /**
     * JEI 19.57 screen-render ABI. All five methods must exist so layout, background and
     * foreground overlay paths are guarded together rather than applying a partial mixin.
     */
    static boolean hasModernGuiRenderGuardContract(ClassNode handler) {
        return handler != null
            && Requirement.method("", "updateForScreenRender",
                "(Lnet/minecraft/client/gui/screens/Screen;II)V").isPresentIn(handler)
            && Requirement.method("", "drawForScreenBackground",
                "(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/gui/GuiGraphics;)V")
                .isPresentIn(handler)
            && Requirement.method("", "drawForScreenForeground",
                "(Lnet/minecraft/client/gui/screens/Screen;Lnet/minecraft/client/gui/GuiGraphics;II)V")
                .isPresentIn(handler)
            && Requirement.method("", "onGuiInit",
                "(Lnet/minecraft/client/gui/screens/Screen;)V").isPresentIn(handler)
            && Requirement.method("", "onGuiOpen",
                "(Lnet/minecraft/client/gui/screens/Screen;)V").isPresentIn(handler);
    }

    private boolean shouldApplyGuiRenderGuardMixin(String mixinClassName) {
        if (!hasRuntimeAccessContract(readTarget("mezz.jei.common.Internal"))) {
            LOGGER.warn("JEI startup render guard disabled: nullable runtime field ABI is unavailable");
            return false;
        }
        //? if >=26.1 {
        /*return false;
        *///?} else {
        ClassNode handler = readTarget("mezz.jei.gui.events.GuiEventHandler");
        boolean legacy = hasLegacyGuiRenderGuardContract(handler);
        boolean modern = hasModernGuiRenderGuardContract(handler);
        if (!legacy && !modern && !loggedMissingGuiRenderGuard) {
            loggedMissingGuiRenderGuard = true;
            LOGGER.warn(
                "JEI Optimize turned off its startup JEI render guard: this JEI build's "
                    + "GuiEventHandler has no verified screen-render ABI. JEI keeps its normal behavior."
            );
        }
        if (GUI_RENDER_GUARD_MIXIN.equals(mixinClassName)) {
            return legacy && !modern;
        }
        return modern && !legacy;
        //?}
    }

    static boolean hasLegacyLayoutTickContract(ClassNode screen, ClassNode layouts) {
        if (screen == null || layouts == null) {
            return false;
        }
        String menu = "Lnet/minecraft/world/inventory/AbstractContainerMenu;";
        String tick = "(" + menu + ")V";
        boolean ticksPage = false;
        boolean ticksScreen = false;
        for (MethodNode method : screen.methods) {
            if (!method.desc.equals("()V")) {
                continue;
            }
            boolean installed = false;
            boolean refreshed = false;
            for (AbstractInsnNode instruction : method.instructions) {
                if (!(instruction instanceof MethodInsnNode call)) {
                    continue;
                }
                if (call.owner.equals(layouts.name)) {
                    if (call.name.equals("setRecipeLayoutsWithButtons") && call.desc.equals("(Ljava/util/List;)V")) {
                        installed = true;
                    } else if (call.name.equals("tick") && call.desc.equals(tick)) {
                        refreshed = true;
                        ticksPage |= installed;
                    }
                } else if (refreshed && call.owner.equals("mezz/jei/gui/recipes/IRecipeGuiLogic")
                    && call.name.equals("tick") && call.desc.equals("()V")) {
                    ticksScreen = true;
                }
            }
        }
        if (!ticksPage || !ticksScreen) {
            return false;
        }
        for (MethodNode method : layouts.methods) {
            if (method.name.equals("tick") && method.desc.equals(tick)) {
                for (AbstractInsnNode instruction : method.instructions) {
                    if (instruction instanceof MethodInsnNode call && call.name.equals("tick")
                        && call.owner.equals("mezz/jei/gui/recipes/RecipeLayoutWithButtons")
                        && call.desc.equals("(" + menu + "Lnet/minecraft/world/entity/player/Player;)V")) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static boolean hasLegacyStartupGridRefreshContract(ClassNode grid) {
        String owner = "mezz/jei/gui/overlay/IngredientGridWithNavigation";
        if (grid == null || !owner.equals(grid.name)) {
            return false;
        }
        for (MethodNode method : grid.methods) {
            if (!method.name.equals("lambda$new$0")
                || !method.desc.equals("(Lmezz/jei/common/config/IClientConfig;)V")
                || (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
                continue;
            }
            int activeChecks = 0, settingReads = 0, layoutUpdates = 0;
            for (AbstractInsnNode instruction : method.instructions) {
                if (!(instruction instanceof MethodInsnNode invocation)) {
                    int opcode = instruction.getOpcode();
                    if (opcode >= 0 && opcode != Opcodes.ALOAD && opcode != Opcodes.ILOAD
                        && opcode != Opcodes.ISTORE && opcode != Opcodes.IFEQ
                        && opcode != Opcodes.IFNE && opcode != Opcodes.GOTO && opcode != Opcodes.RETURN) {
                        return false;
                    }
                    continue;
                }
                if (invocation.owner.equals(owner) && invocation.name.equals("isActive")
                    && invocation.desc.equals("()Z")) {
                    activeChecks++;
                } else if (invocation.owner.equals("mezz/jei/common/config/IClientConfig")
                    && invocation.name.equals("isAddingBookmarksToFrontEnabled") && invocation.desc.equals("()Z")) {
                    settingReads++;
                } else if (invocation.owner.equals(owner) && invocation.name.equals("updateLayout")
                    && invocation.desc.equals("(Z)V")) {
                    layoutUpdates++;
                } else {
                    return false;
                }
            }
            return activeChecks == 1 && settingReads == 1 && layoutUpdates == 1;
        }
        return false;
    }

    /**
     * JEI 15.20-15.74, 19.27-19.70 and 29.43-29.53 create a recipe bookmark's category icon in
     * {@code createRenderOverlay()}, and that icon's constructor reads the published runtime.
     */
    static boolean hasRecipeBookmarkIconContract(ClassNode element) {
        if (element == null || !"mezz/jei/gui/overlay/elements/RecipeBookmarkElement".equals(element.name)) {
            return false;
        }
        for (MethodNode method : element.methods) {
            if (!method.name.equals("createRenderOverlay")
                || !method.desc.equals("()Lmezz/jei/api/gui/drawable/IDrawable;")
                || (method.access & (Opcodes.ACC_STATIC | Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0) {
                continue;
            }
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof TypeInsnNode type && type.getOpcode() == Opcodes.NEW
                    && type.desc.equals("mezz/jei/gui/overlay/elements/RecipeBookmarkElement$RecipeBookmarkIcon")) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean hasStartupGridRefreshContract(ClassNode grid) {
        if (grid == null) {
            return false;
        }
        String owner = "mezz/jei/gui/overlay/ingredients/IngredientGridWithNavigation";
        for (MethodNode method : grid.methods) {
            if (!method.name.equals("lambda$new$0") || !method.desc.equals("()V")) {
                continue;
            }
            boolean readsAnchor = false;
            boolean updatesLayout = false;
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode invocation && invocation.owner.equals(owner)) {
                    readsAnchor |= invocation.name.equals("getPageAnchorElement")
                        && invocation.desc.equals("()Lmezz/jei/gui/overlay/elements/IElement;");
                    updatesLayout |= invocation.name.equals("updateLayoutKeepingPageAnchorVisible")
                        && invocation.desc.equals("(Lmezz/jei/gui/overlay/elements/IElement;)V");
                }
            }
            return readsAnchor && updatesLayout;
        }
        return false;
    }

    private boolean isFactoryFilterCompatible() {
        return hasIngredientFilterFactoryContract(readTarget("mezz.jei.gui.ingredients.IngredientFilter"))
            && hasTooltipLowMemoryContract(readTarget("mezz.jei.common.config.IClientConfig"));
    }

    private static boolean hasAliManagedWait(ClassNode target) {
        if (target == null) {
            return false;
        }
        // The redirect takes no arguments from register itself. Only its timed wait matters.
        for (MethodNode method : target.methods) {
            if (!method.name.equals("register") || (method.access & Opcodes.ACC_STATIC) == 0) {
                continue;
            }
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEVIRTUAL
                    && call.owner.equals("java/util/concurrent/CompletableFuture") && call.name.equals("get")
                    && call.desc.equals("(JLjava/util/concurrent/TimeUnit;)Ljava/lang/Object;")) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean hasMineColoniesAttributeContract(ClassNode target) {
        if (target == null) { return false; }
        String descriptor = "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/entity/ai/attributes/Attribute;)D";
        for (MethodNode method : target.methods) {
            if (!method.name.equals("getItemStackAttributeValue") || !method.desc.equals(descriptor)
                || (method.access & Opcodes.ACC_STATIC) == 0) {
                continue;
            }
            int modifierCollections = 0;
            int iterations = 0;
            int instances = 0;
            boolean addsTransient = false;
            boolean readsValue = false;
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof MethodInsnNode invocation) {
                    if (invocation.owner.equals("net/minecraft/world/entity/ai/attributes/AttributeInstance")
                        && invocation.name.equals("<init>")
                        && invocation.desc.equals("(Lnet/minecraft/world/entity/ai/attributes/Attribute;Ljava/util/function/Consumer;)V")) {
                        instances++;
                    }
                    if (invocation.owner.equals("com/google/common/collect/Multimap") && invocation.name.equals("get")
                        && invocation.desc.equals("(Ljava/lang/Object;)Ljava/util/Collection;")) {
                        modifierCollections++;
                    }
                    if (invocation.owner.equals("java/util/Collection") && invocation.name.equals("forEach")
                        && invocation.desc.equals("(Ljava/util/function/Consumer;)V")) {
                        iterations++;
                    }
                    readsValue |= invocation.owner.equals("net/minecraft/world/entity/ai/attributes/AttributeInstance")
                        && (invocation.name.equals("getValue") || invocation.name.equals("m_22135_"))
                        && invocation.desc.equals("()D");
                } else if (instruction instanceof InvokeDynamicInsnNode dynamic) {
                    for (Object argument : dynamic.bsmArgs) {
                        if (argument instanceof Handle handle) {
                            addsTransient |= handle.getOwner().equals("net/minecraft/world/entity/ai/attributes/AttributeInstance")
                                && (handle.getName().equals("addTransientModifier") || handle.getName().equals("m_22118_"))
                                && handle.getDesc().equals("(Lnet/minecraft/world/entity/ai/attributes/AttributeModifier;)V");
                        }
                    }
                }
            }
            return instances == 1 && modifierCollections == 1 && iterations == 1 && addsTransient && readsValue;
        }
        return false;
    }

    private boolean shouldApplyClientTaskPumpGuard(String targetClassName) {
        ClassNode target = readTarget(targetClassName);
        if (target != null) {
            for (Requirement requirement : CLIENT_TASK_PUMP_GUARD_REQUIREMENTS) {
                if (requirement.isPresentIn(target)) {
                    LOGGER.debug(
                        "JEI Optimize enabled its off-main client task-pump guard against {} {}.",
                        targetClassName,
                        requirement.describe()
                    );
                    return true;
                }
            }
        }
        LOGGER.warn(
            "JEI Optimize turned off its off-main client task-pump guard: {} declares neither verified "
                + "pollTask()Z nor m_7245_()Z. JEI keeps its normal behavior; the mod needs an update for this "
                + "Minecraft version.",
            targetClassName
        );
        return false;
    }

    private boolean orderedItemView() {
        return PublicationCallbackContract.orderedTypedView(
            readTarget("mezz.jei.library.ingredients.IngredientManager"),
            readTarget("mezz.jei.library.ingredients.IngredientInfo"));
    }

    private boolean anotherStartupOwner() {
        if (Boolean.getBoolean("jet.externalStartupOwner")) return true;
        // A standalone bytecode inspection has no launcher and cannot bootstrap Mixins.
        if (!mixinHostLoaded) return false;
        try {
            for (var config : org.spongepowered.asm.mixin.Mixins.getConfigs()) {
                String name = config.getName();
                for (String part : name.split("[./]")) {
                    if (JeiOptCompatibilityState.foreignStartupId(part)) return true;
                }
            }
        } catch (RuntimeException | LinkageError unavailable) {
            // The complete loaded-mod list is checked once more at startup.
            LOGGER.debug("JET cannot inspect the early mixin list", unavailable);
        }
        return false;
    }

    private Startup startupContract() {
        if (startup == null) {
            if (anotherStartupOwner()) {
                startup = new Startup(false, false, Publication.UNSUPPORTED);
                JeiOptCompatibilityState.setStartupContract(startup);
                LOGGER.warn("JET skipped JEI startup hooks because another startup owner was detected");
                return startup;
            }
            startup = StartupMixinContracts.inspect(readTarget(StartupMixinContracts.STARTER),
                readTarget(StartupMixinContracts.CALLER));
            JeiOptCompatibilityState.setStartupContract(startup);
            if (startup.supported() && !Boolean.getBoolean("jet.disableNextGeneration")
                && !Boolean.getBoolean("jet.disableEmptyPluginHandoffs")) {
                JeiOptCompatibilityState.setEmptyCallbacks(PluginStageContract.emptyStages(readTarget(PluginStageContract.API),
                    readTarget(PluginStageContract.LOADER), readTarget(StartupMixinContracts.STARTER)));
            }
            if (startup.supported() && !Boolean.getBoolean("jet.disableNextGeneration")
                && !Boolean.getBoolean("jet.disableOverlappedExtraction")
                && EarlyMixinConfig.get("async.overlappedExtraction", true)) {
                JeiOptCompatibilityState.setOverlappedTextSupported(OverlapContract.supports(
                    readTarget("mezz.jei.gui.search.ElementPrefixParser"), readTarget("mezz.jei.gui.ingredients.ListElementInfo")));
            }
            if (!startup.supported()) {
                LOGGER.warn("JEI Optimize retained synchronous JEI startup because the startup ABI is incomplete: {}", startup);
            }
        }
        return startup;
    }

    static boolean hasPluginCallbackRoutingContract(ClassNode pluginCaller) {
        return StartupMixinContracts.canRouteCallbacks(pluginCaller);
    }

    static boolean hasPluginTimerEndContract(ClassNode pluginCaller) {
        return pluginCaller != null && PLUGIN_TIMER_END.countIn(pluginCaller) == 1;
    }

    private static boolean isGrindstoneRepresentativeMixin(String mixinClassName) {
        return GRINDSTONE_REPRESENTATIVE_MIXIN.equals(mixinClassName)
            || GRINDSTONE_DISENCHANT_LEGACY_MIXIN.equals(mixinClassName)
            || GRINDSTONE_DISENCHANT_MODERN_MIXIN.equals(mixinClassName);
    }

    private boolean shouldApplyGrindstoneRepresentativeMixin(
        String targetClassName,
        String mixinClassName
    ) {
        ClassNode target = readTarget(targetClassName);
        if (target == null) {
            LOGGER.debug(
                "JEI Optimize skipped optional {} because {} is not available.",
                mixinClassName,
                targetClassName
            );
            return false;
        }

        GrindstoneVariant variant = detectGrindstoneVariant(target);
        boolean compatible = hasGrindstoneRepresentativeContract(target);
        if (!compatible) {
            if (GRINDSTONE_REPRESENTATIVE_MIXIN.equals(mixinClassName)) {
                LOGGER.warn(
                    "JEI Optimize turned off grindstone representative recipes: {} has no supported complete ABI. "
                        + "JEI keeps its original grindstone recipes.",
                    targetClassName
                );
            }
            return false;
        }
        if (GRINDSTONE_DISENCHANT_LEGACY_MIXIN.equals(mixinClassName)) {
            return variant == GrindstoneVariant.LEGACY;
        }
        if (GRINDSTONE_DISENCHANT_MODERN_MIXIN.equals(mixinClassName)) {
            return variant == GrindstoneVariant.MODERN;
        }
        return true;
    }

    static boolean hasGrindstoneRepresentativeContract(ClassNode target) {
        return target != null
            && GRINDSTONE_ENTRY_POINT.isPresentIn(target)
            && hasExpectedGrindstoneRepairMethod(target)
            && detectGrindstoneVariant(target) != GrindstoneVariant.NONE;
    }

    static boolean hasAnvilRepresentativeContract(ClassNode recipeMaker, ClassNode enchantmentData) {
        return recipeMaker != null && enchantmentData != null
            && ANVIL_REPRESENTATIVE_ENTRY_POINT.isPresentIn(recipeMaker)
            && ANVIL_REPRESENTATIVE_CAN_ENCHANT.isPresentIn(enchantmentData);
    }

    static GrindstoneVariant detectGrindstoneVariant(ClassNode target) {
        boolean modern = GRINDSTONE_MODERN_CAN_ENCHANT.isPresentIn(target)
            && GRINDSTONE_MODERN_INVOCATION.isPresentIn(target);
        boolean legacy = GRINDSTONE_LEGACY_INVOCATIONS.stream()
            .anyMatch(requirement -> requirement.isPresentIn(target));
        if (modern == legacy) {
            return GrindstoneVariant.NONE;
        }
        if (modern) {
            return GrindstoneVariant.MODERN;
        }
        return GrindstoneVariant.LEGACY;
    }

    private static boolean hasExpectedGrindstoneRepairMethod(ClassNode target) {
        //? if forge || >=26.1 {
        return Requirement.method(
            "",
            "getRepairRecipes",
            "(Lmezz/jei/common/platform/IPlatformRecipeHelper;"
                + "Lmezz/jei/api/runtime/IIngredientManager;"
                + "Lnet/minecraft/world/inventory/GrindstoneMenu;)Ljava/util/stream/Stream;"
        ).isPresentIn(target);
        //?} else {
        /*// JEI 19.36+ adds the grindstone menu to the repair generator.
        return Requirement.methodAnyOf(
            "",
            "getRepairRecipes",
            "(Lmezz/jei/common/platform/IPlatformRecipeHelper;"
                + "Lmezz/jei/api/runtime/IIngredientManager;)Ljava/util/stream/Stream;",
            "(Lmezz/jei/common/platform/IPlatformRecipeHelper;"
                + "Lmezz/jei/api/runtime/IIngredientManager;"
                + "Lnet/minecraft/world/inventory/GrindstoneMenu;)Ljava/util/stream/Stream;"
        ).isPresentIn(target);
        *///?}
    }

    static boolean hasUnsafeRecipeDiagnostics(ClassNode target) {
        if (target == null) {
            return false;
        }
        for (MethodNode method : target.methods) {
            if (!RECIPE_DEBUG_INVOCATION.enclosingMethod().equals(method.name)
                || !RECIPE_DEBUG_INVOCATION.enclosingDescriptor().equals(method.desc)) {
                continue;
            }
            int invocationCount = 0;
            boolean markerAfterSecondInvocation = false;
            for (AbstractInsnNode instruction = method.instructions.getFirst();
                 instruction != null;
                 instruction = instruction.getNext()) {
                if (RECIPE_DEBUG_INVOCATION.matches(instruction)) {
                    invocationCount++;
                } else if (invocationCount == 2
                    && instruction instanceof LdcInsnNode constant
                    && UNHANDLED_RECIPE_DEBUG_MESSAGE.equals(constant.cst)) {
                    markerAfterSecondInvocation = true;
                }
            }
            return invocationCount == 3 && markerAfterSecondInvocation;
        }
        return false;
    }

    private boolean isSophisticatedShulkerCompatible() {
        if (sophisticatedShulkerCompatibility != null) {
            return sophisticatedShulkerCompatibility;
        }
        ClassNode wrapper = readTarget(SOPHISTICATED_SHULKER_RECIPE_CLASS);
        if (wrapper == null) {
            sophisticatedShulkerCompatibility = false;
            return false;
        }
        ClassNode helper = readTarget(EXTENDABLE_RECIPE_HELPER_CLASS);
        if (helper == null) {
            // JEI 1.21.1 and later no longer have this helper, so there is nothing to reuse.
            LOGGER.debug("JEI Optimize skipped Sophisticated Storage shulker recipe extension reuse: not needed with this JEI build.");
            sophisticatedShulkerCompatibility = false;
            return false;
        }
        boolean compatible = hasSophisticatedShulkerContract(helper, wrapper);
        sophisticatedShulkerCompatibility = compatible;
        if (!compatible) {
            LOGGER.warn(
                "JEI Optimize disabled Sophisticated Storage shulker recipe extension reuse because its complete ABI changed."
            );
        }
        return compatible;
    }

    private boolean shouldApplyMekanismLiquificationMixin() {
        //? if forge || >=26.1 {
        return false;
        //?} else {
        /*if (readTarget(MEKANISM_JEI_PLUGIN_CLASS) == null) {
            LOGGER.debug("JEI Optimize skipped Mekanism Nutritional Liquifier compaction: this Mekanism JEI integration is not installed.");
            return false;
        }
        return isAtomicFeatureCompatible(MEKANISM_LIQUIFICATION_FEATURE, false);
        *///?}
    }

    /** NeoForge 1.21.1 Mekanism releases. */
    static boolean hasMekanismLiquificationContract(Function<String, ClassNode> targets) {
        return checkAtomicFeature(MEKANISM_LIQUIFICATION_FEATURE, targets).compatible();
    }

    /** Forge 1.20.1 Mekanism releases. */
    static boolean hasMekanismNutritionalContract(Function<String, ClassNode> targets) {
        return checkAtomicFeature(MEKANISM_NUTRITIONAL_FEATURE, targets).compatible();
    }

    enum StorageInMotionSubtypes {
        NOT_INSTALLED,
        OWN_TABLE,
        SHARED_TABLE
    }

    static StorageInMotionSubtypes classifyStorageInMotionSubtypes(ClassNode plugin) {
        if (plugin == null) {
            return StorageInMotionSubtypes.NOT_INSTALLED;
        }
        if (SOPHISTICATED_SUBTYPE_TABLE_INVOCATION.countIn(plugin) == 0
            && STORAGE_IN_MOTION_OWN_SUBTYPE_TABLE_INVOCATION.countIn(plugin) > 0) {
            return StorageInMotionSubtypes.OWN_TABLE;
        }
        return StorageInMotionSubtypes.SHARED_TABLE;
    }

    static boolean hasSophisticatedShulkerContract(ClassNode helper, ClassNode wrapper) {
        return helper != null
            && wrapper != null
            && Requirement.field("", "cache", "Ljava/util/Map;").isPresentIn(helper)
            && Requirement.method(
                "",
                "getOptionalRecipeExtension",
                "(Ljava/lang/Object;)Ljava/util/Optional;"
            ).isPresentIn(helper)
            && Requirement.field(
                "",
                "compose",
                "Lnet/minecraft/world/item/crafting/ShapelessRecipe;"
            ).isPresentIn(wrapper);
    }

    private boolean isAtomicFeatureCompatible(AtomicFeature feature, boolean variant) {
        Boolean cached = atomicFeatureCompatibility.get(feature);
        if (cached != null) {
            return cached;
        }

        AtomicFeatureCheck check = checkAtomicFeature(feature, this::readTarget);
        boolean compatible = check.compatible();
        boolean sawTarget = check.sawTarget();
        String missing = check.missing();
        atomicFeatureCompatibility.put(feature, compatible);
        if (!compatible) {
            if (variant) {
                LOGGER.debug(
                    "JEI Optimize skipped optional {} variant because its complete ABI contract is missing {}.",
                    feature.name(), missing);
            } else if (sawTarget) {
                LOGGER.warn(
                    "JEI Optimize turned off its {} optimization because its complete ABI contract is missing {}. "
                        + "The target mod keeps its normal behavior.",
                    feature.name(), missing);
            } else {
                LOGGER.debug(
                    "JEI Optimize skipped optional {} because its target mod is not installed.",
                    feature.name());
            }
        }
        return compatible;
    }

    private static AtomicFeatureCheck checkAtomicFeature(
        AtomicFeature feature,
        Function<String, ClassNode> targetResolver
    ) {
        // Shared libraries and the base mod cannot establish that an optional integration is installed.
        if (feature == MINECOLONIES_TWEAKS_FEATURE && targetResolver.apply(MINECOLONIES_TWEAKS_EXTENSION_CLASS) == null
            && targetResolver.apply(MINECOLONIES_TWEAKS_TAGS_CLASS) == null) {
            return new AtomicFeatureCheck(false, false, "class " + MINECOLONIES_TWEAKS_EXTENSION_CLASS);
        }
        if (feature == TINKERS_CASTING_FEATURE && targetResolver.apply(TINKERS_PLUGIN) == null
            && targetResolver.apply(TINKERS_CASTING_RECIPE) == null) {
            return new AtomicFeatureCheck(false, false, "class " + TINKERS_PLUGIN);
        }
        if (feature == THERMAL_STIRLING_FEATURE && targetResolver.apply(THERMAL_EXPANSION_PLUGIN) == null
            && targetResolver.apply("cofh.thermal.expansion.ThermalExpansion") == null) {
            return new AtomicFeatureCheck(false, false, "class " + THERMAL_EXPANSION_PLUGIN);
        }
        boolean sawTarget = false;
        String missing = null;
        for (TargetRequirement targetRequirement : feature.targets()) {
            ClassNode target = targetResolver.apply(targetRequirement.className());
            if (target == null) {
                if (missing == null) {
                    missing = "class " + targetRequirement.className();
                }
                continue;
            }
            sawTarget = true;
            for (Requirement requirement : targetRequirement.requirements()) {
                if (!requirement.isPresentIn(target) && missing == null) {
                    missing = targetRequirement.className() + " " + requirement.describe();
                }
            }
        }
        for (InvocationTargetRequirement invocationTarget : feature.invocations()) {
            ClassNode target = targetResolver.apply(invocationTarget.className());
            if (target == null) {
                if (missing == null) {
                    missing = "class " + invocationTarget.className();
                }
                continue;
            }
            sawTarget = true;
            int invocationCount = invocationTarget.requirement().countIn(target);
            boolean invocationCompatible = invocationTarget.expectedCount() == 0
                ? invocationCount > 0
                : invocationCount == invocationTarget.expectedCount();
            if (!invocationCompatible && missing == null) {
                missing = invocationTarget.className() + " " + invocationTarget.requirement().describe()
                    + (invocationTarget.expectedCount() == 0
                        ? ""
                        : " exactly " + invocationTarget.expectedCount() + " time(s)");
            }
        }
        if (feature == IRONS_SPELLS_FEATURE && missing == null
            && !hasIronsSpellsScrollHolder(targetResolver.apply("io.redspace.ironsspellbooks.registries.ItemRegistry"))) {
            missing = "public static SCROLL with a supported Forge or NeoForge registry holder";
        }
        if (feature == IRONS_SPELLS_FEATURE && missing == null && !hasIronsSpellsAccess(targetResolver)) {
            missing = "callable Iron's Spells factories, instance recipe fields and public accessors";
        }
        return new AtomicFeatureCheck(missing == null, sawTarget, missing);
    }

    private static boolean hasIronsSpellsAccess(Function<String, ClassNode> targetResolver) {
        for (TargetRequirement targetRequirement : IRONS_SPELLS_FEATURE.targets()) {
            ClassNode target = targetResolver.apply(targetRequirement.className());
            for (Requirement requirement : targetRequirement.requirements()) {
                if (requirement.isField()) {
                    if (!requirement.memberName().equals("SCROLL") && target.fields.stream().anyMatch(field ->
                        field.name.equals(requirement.memberName()) && (field.access & Opcodes.ACC_STATIC) != 0)) {
                        return false;
                    }
                    continue;
                }
                String name = requirement.memberName();
                boolean staticMethod = name.equals("getRecipes") || name.equals("getEnabledSpells") || name.equals("createScrollContainer");
                for (MethodNode method : target.methods) {
                    if (!name.equals(method.name) || !requirement.descriptor().equals(method.desc)) {
                        continue;
                    }
                    if (((method.access & Opcodes.ACC_STATIC) != 0) != staticMethod
                        || (!name.equals("getRecipes") && (method.access & Opcodes.ACC_PUBLIC) == 0)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static boolean hasIronsSpellsScrollHolder(ClassNode registry) {
        int requiredAccess = Opcodes.ACC_PUBLIC | Opcodes.ACC_STATIC;
        return registry != null && registry.fields.stream().anyMatch(field -> field.name.equals("SCROLL")
            && (field.access & requiredAccess) == requiredAccess
            && (field.desc.equals("Lnet/minecraftforge/registries/RegistryObject;")
                || field.desc.equals("Lnet/neoforged/neoforge/registries/DeferredHolder;")));
    }

    static boolean hasCompatibilityContract(String mixinName, Function<String, ClassNode> targetResolver) {
        AtomicFeature feature = ATOMIC_FEATURES.get(MIXIN_PACKAGE + mixinName);
        return feature != null && checkAtomicFeature(feature, targetResolver).compatible();
    }

    private ClassNode readTarget(String targetClassName) {
        if (targetCache.containsKey(targetClassName)) {
            return targetCache.get(targetClassName);
        }
        ClassNode node = null;
        try {
            IClassBytecodeProvider provider = MixinService.getService().getBytecodeProvider();
            try {
                node = provider.getClassNode(targetClassName);
            } catch (ClassNotFoundException e) {
                node = provider.getClassNode(targetClassName.replace('.', '/'));
            }
        } catch (ClassNotFoundException absent) {
            // Optional mods and alternate JEI layouts routinely miss both names.
            LOGGER.debug("JEI Optimize target class {} is absent", targetClassName);
        } catch (Exception | LinkageError e) {
            LOGGER.debug("JEI Optimize could not read target class {}", targetClassName, e);
        }
        targetCache.put(targetClassName, node);
        return node;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
        // The declarations in the mixin config have now been selected. preApply and
        // postApply receive live class nodes directly, so no ASM graphs need to survive.
        LOGGER.debug("JEI Optimize releasing {} cached Mixin target lookups", targetCache.size());
        targetCache.clear();
        atomicFeatureCompatibility.clear();
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        if (DIRECT_SEARCH_FILTER_MIXIN.equals(mixinClassName) || FACTORY_FILTER_MIXIN.equals(mixinClassName)) {
            JeiOptCompatibilityState.setDeferredVisibilitySupported(hasDeferredVisibilityContract(targetClass));
        }
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
        //? if forge {
        if ((MIXIN_PACKAGE + "GrindstoneStackProbeMixin").equals(mixinClassName)) {
            try {
                GrindstoneCandidateContract.inspectStack(targetClass, this::readTarget);
            } finally {
                targetCache.clear();
            }
        }
        //?}
        if (STARTER_MIXIN.equals(mixinClassName) && startup != null && startup.supported()
            && !StartupMixinContracts.hasAppliedHooks(targetClass, startup.publication())) {
            JeiOptCompatibilityState.setAsyncStartupSupported(false);
            LOGGER.warn("JEI Optimize retained synchronous JEI startup because required startup hooks did not apply.");
        }
        if (PLUGIN_CALLER_MIXIN.equals(mixinClassName)) {
            // A different mixin may have redirected the timer call since shouldApplyMixin.
            JeiOptCompatibilityState.setPluginTimerEndSupported(hasPluginTimerEndContract(targetClass));
        }
    }

    private record AtomicFeatureCheck(boolean compatible, boolean sawTarget, String missing) {
    }

    enum GrindstoneVariant {
        LEGACY,
        MODERN,
        NONE
    }
}

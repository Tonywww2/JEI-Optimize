package com.tonywww.jeioptimize.platform.jei.selection;

import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.List;
import java.util.Map;

/** Member descriptors and invocation checks used during Mixin selection. No game classes are loaded. */
final class MixinRequirements {
    private MixinRequirements() {
    }

    static final String MIXIN_PACKAGE = "com.tonywww.jeioptimize.platform.mixin.";
    static final String STARTER_MIXIN = MIXIN_PACKAGE + "JeiStarterMixin";
    static final String PLUGIN_CALLER_MIXIN = MIXIN_PACKAGE + "PluginCallerMixin";
    static final String STARTER_RUNTIME_CALLBACKS_MIXIN = MIXIN_PACKAGE + "JeiStarterRuntimeCallbacksMixin";
    static final String STARTER_PUBLISH_LEGACY_MIXIN = MIXIN_PACKAGE + "JeiStarterPublishLegacyMixin";
    static final String STARTER_PUBLISH_MODERN_MIXIN = MIXIN_PACKAGE + "JeiStarterPublishModernMixin";
    static final String GUI_RENDER_GUARD_MIXIN = MIXIN_PACKAGE + "JeiGuiRenderGuardMixin";
    static final String GUI_RENDER_GUARD_MODERN_MIXIN = MIXIN_PACKAGE + "JeiGuiRenderGuardModernMixin";
    static final String CLIENT_TASK_PUMP_GUARD_MIXIN =
        MIXIN_PACKAGE + "ClientTaskPumpGuardMixin";
    static final String CELESTIAL_REINFORCE_MIXIN =
        MIXIN_PACKAGE + "compat.celestialforge.CelestialForgeReinforceRecipeMixin";
    static final String ULTIMATE_CAR_BUILDER_MIXIN =
        MIXIN_PACKAGE + "compat.ultimatecar.UltimateCarRecipeBuilderMixin";
    static final String ULTIMATE_CAR_CATEGORY_MIXIN =
        MIXIN_PACKAGE + "compat.ultimatecar.UltimateCarRecipeCategoryMixin";
    static final String IRON_FURNACES_PLUGIN_MIXIN =
        MIXIN_PACKAGE + "compat.ironfurnaces.IronFurnacesJeiPluginMixin";
    static final String IRON_FURNACES_CATEGORY_MIXIN =
        MIXIN_PACKAGE + "compat.ironfurnaces.IronFurnacesGeneratorCategoryMixin";
    static final String IRONS_SPELLS_MAKER_MIXIN =
        MIXIN_PACKAGE + "compat.irons.IronsSpellsArcaneAnvilMakerMixin";
    static final String IRONS_SPELLS_RECIPE_MIXIN =
        MIXIN_PACKAGE + "compat.irons.IronsSpellsArcaneAnvilRecipeMixin";
    static final String IRONS_SPELLS_RECIPE_CLASS =
        "io.redspace.ironsspellbooks.jei.ArcaneAnvilJeiRecipe";
    static final String GENERATOR_GALORE_PLUGIN_MIXIN =
        MIXIN_PACKAGE + "compat.generatorgalore.GeneratorGaloreJeiPluginMixin";
    static final String MEKANISM_RECIPE_REGISTRY_MIXIN =
        MIXIN_PACKAGE + "compat.mekanism.MekanismRecipeRegistryHelperMixin";
    static final String MEKANISM_LIQUIFICATION_MIXIN =
        MIXIN_PACKAGE + "compat.mekanism.MekanismJeiLiquificationMixin";
    /** Forge 1.20.1 releases. */
    static final String MEKANISM_LEGACY_JEI_HELPER_CLASS = "mekanism.client.jei.RecipeRegistryHelper";
    /** NeoForge 1.21.1 releases. */
    static final String MEKANISM_JEI_PLUGIN_CLASS = "mekanism.client.recipe_viewer.jei.MekanismJEI";
    static final String GTCEU_RECIPE_REGISTRATION_MIXIN =
        MIXIN_PACKAGE + "compat.gtceu.GtceuRecipeRegistrationMixin";
    static final String GTCEU_RECIPE_CATEGORY_CLASS =
        "com.gregtechceu.gtceu.integration.jei.recipe.GTRecipeJEICategory";
    static final String MINECOLONIES_JEI_PLUGIN_MIXIN =
        MIXIN_PACKAGE + "compat.minecolonies.MineColoniesJeiPluginMixin";
    static final String MINECOLONIES_EQUIPMENT_TYPE_MIXIN =
        MIXIN_PACKAGE + "compat.minecolonies.MineColoniesEquipmentTypeEntryMixin";
    static final String MINECOLONIES_ATTRIBUTE_MODIFIERS_MIXIN =
        MIXIN_PACKAGE + "compat.minecolonies.MineColoniesAttributeModifiersMixin";
    static final String MINECOLONIES_TWEAKS_EXTENSION_MIXIN =
        MIXIN_PACKAGE + "compat.minecolonies.MineColoniesTweaksToolTypeExtensionMixin";
    static final String MINECOLONIES_TWEAKS_TAGS_MIXIN =
        MIXIN_PACKAGE + "compat.minecolonies.MineColoniesTweaksToolTypeTagsMixin";
    static final String MINECOLONIES_JEI_PLUGIN_CLASS =
        "com.minecolonies.core.compatibility.jei.JEIPlugin";
    static final String MINECOLONIES_TOOLS_ANALYZER_CLASS =
        "com.minecolonies.core.colony.crafting.ToolsAnalyzer";
    static final String MINECOLONIES_EQUIPMENT_TYPE_CLASS =
        "com.minecolonies.api.equipment.registry.EquipmentTypeEntry";
    static final String MINECOLONIES_TWEAKS_EXTENSION_CLASS =
        "steve_gall.minecolonies_tweaks.api.common.tool.ToolTypeExtension";
    static final String MINECOLONIES_TWEAKS_TAGS_CLASS =
        "steve_gall.minecolonies_tweaks.api.common.tool.ToolTypeTags";
    static final String THERMAL_EXPANSION_PLUGIN_MIXIN =
        MIXIN_PACKAGE + "compat.thermal.ThermalExpansionJeiPluginMixin";
    static final String TINKERS_PLUGIN_MIXIN = MIXIN_PACKAGE + "compat.tconstruct.TinkersJeiPluginMixin";
    static final String EMBERS_PLUGIN_MIXIN = MIXIN_PACKAGE + "compat.embers.EmbersJeiPluginMixin";
    static final String EMBERS_CATEGORY_MIXIN =
        MIXIN_PACKAGE + "compat.embers.EmbersDawnstoneAnvilCategoryMixin";
    static final String SFM_FALLING_ANVIL_MIXIN =
        MIXIN_PACKAGE + "compat.sfm.SfmFallingAnvilCategoryMixin";
    static final String JEED_EFFECT_CLICK_MIXIN =
        MIXIN_PACKAGE + "compat.jeed.JeedEffectClickGuardMixin";
    static final String BREWING_INDEX_FORGE_MIXIN = MIXIN_PACKAGE + "BrewingRecipeIndexForgeMixin";
    static final String BREWING_INDEX_NEO_MIXIN = MIXIN_PACKAGE + "BrewingRecipeIndexNeoMixin";
    static final String FORGE_ANVIL_BATCH_MIXIN = MIXIN_PACKAGE + "ForgeMenuBatchMixin$Anvil";
    static final String FORGE_GRINDSTONE_BATCH_MIXIN = MIXIN_PACKAGE + "ForgeMenuBatchMixin$Grindstone";
    static final String MENU_COMBINER_GUARD_MIXIN = MIXIN_PACKAGE + "MenuSlotUpdateGuardMixin$ItemCombiner";
    static final String MENU_GRINDSTONE_GUARD_MIXIN = MIXIN_PACKAGE + "MenuSlotUpdateGuardMixin$Grindstone";
    static final String LEGACY_RECIPE_LAYOUT_MIXIN = MIXIN_PACKAGE + "RecipeGuiLogicLegacyMixin";
    static final String ANVIL_REPRESENTATIVE_CONTEXT_MIXIN =
        MIXIN_PACKAGE + "AnvilRepresentativeContextMixin";
    static final String ANVIL_ENCHANTMENT_REPRESENTATIVE_MIXIN =
        MIXIN_PACKAGE + "AnvilEnchantmentRepresentativeMixin";
    static final String GRINDSTONE_REPRESENTATIVE_MIXIN = MIXIN_PACKAGE + "GrindstoneRepresentativeMixin";
    static final String GRINDSTONE_DISENCHANT_LEGACY_MIXIN =
        MIXIN_PACKAGE + "GrindstoneDisenchantLegacyMixin";
    static final String GRINDSTONE_DISENCHANT_MODERN_MIXIN =
        MIXIN_PACKAGE + "GrindstoneDisenchantModernMixin";
    static final String RECIPE_MANAGER_SAFE_DIAGNOSTIC_MIXIN =
        MIXIN_PACKAGE + "RecipeManagerSafeDiagnosticMixin";
    static final String EXTENDABLE_RECIPE_HELPER_MIXIN =
        MIXIN_PACKAGE + "ExtendableRecipeCategoryHelperMixin";
    static final String STORAGE_IN_MOTION_SUBTYPE_MIXIN =
        MIXIN_PACKAGE + "compat.storageinmotion.StorageInMotionSubtypeMixin";
    static final String SOPHISTICATED_SHULKER_ACCESSOR_MIXIN =
        MIXIN_PACKAGE + "accessor.SophisticatedStorageShulkerRecipeAccessor";
    static final String EXTENDABLE_RECIPE_HELPER_CLASS =
        "mezz.jei.library.recipes.ExtendableRecipeCategoryHelper";
    static final String SOPHISTICATED_SHULKER_RECIPE_CLASS =
        "net.p3pp3rf1y.sophisticatedstorage.crafting.ShulkerBoxFromVanillaShapelessRecipe";
    static final String SOPHISTICATED_STORAGE_JEI_PLUGIN_CLASS =
        "net.p3pp3rf1y.sophisticatedstorage.compat.recipeviewers.jei.StorageJeiPlugin";
    static final String STORAGE_IN_MOTION_JEI_PLUGIN_CLASS =
        "net.p3pp3rf1y.sophisticatedstorageinmotion.compat.recipeviewers.jei.StorageInMotionJeiPlugin";
    static final String ANVIL_RECIPE_MAKER_CLASS =
        "mezz.jei.library.plugins.vanilla.anvil.AnvilRecipeMaker";
    static final String ANVIL_ENCHANTMENT_DATA_CLASS = ANVIL_RECIPE_MAKER_CLASS + "$EnchantmentData";
    static final Requirement ANVIL_REPRESENTATIVE_ENTRY_POINT = Requirement.method(
        "anvil representative recipes",
        "getAnvilRecipes",
        "(Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;"
            + "Lmezz/jei/api/runtime/IIngredientManager;"
            //? if >=26.1 {
            /*+ "Lnet/minecraft/util/context/ContextMap;"
            *///?}
            + ")Ljava/util/List;"
    );
    /** Forge JEI and early NeoForge 1.21.1 builds pass only the item; later builds add a platform helper. */
    static final Requirement ANVIL_REPRESENTATIVE_CAN_ENCHANT = Requirement.methodAnyOf(
        "anvil representative recipes",
        "canEnchant",
        "(Lnet/minecraft/world/item/ItemStack;)Z",
        "(Lmezz/jei/common/platform/IPlatformItemStackHelper;Lnet/minecraft/world/item/ItemStack;)Z"
    );
    static final InvocationRequirement RECIPE_DEBUG_INVOCATION = new InvocationRequirement(
        "addRecipe",
        "(Lmezz/jei/api/recipe/category/IRecipeCategory;Ljava/lang/Object;Ljava/util/Set;)Z",
        "mezz/jei/library/util/RecipeDebugUtil",
        "getDebugInfoFromRecipe",
        "(Ljava/lang/Object;Lmezz/jei/api/recipe/category/IRecipeCategory;"
            + "Lmezz/jei/api/runtime/IIngredientManager;)Ljava/lang/String;"
    );
    static final String UNHANDLED_RECIPE_DEBUG_MESSAGE =
        "Recipe not added because the recipe category cannot handle it: {}";
    static final String PLUGIN_CALLBACK_DESCRIPTOR =
        "(Ljava/lang/String;Ljava/util/List;Ljava/util/function/Consumer;)V";
    static final InvocationRequirement PLUGIN_TIMER_END = new InvocationRequirement(
        "callOnPlugins", PLUGIN_CALLBACK_DESCRIPTOR, "mezz/jei/library/load/PluginCallerTimer", "end", "()V"
    );
    static final List<Requirement> CLIENT_TASK_PUMP_GUARD_REQUIREMENTS = List.of(
        Requirement.method("off-main client task-pump guard", "pollTask", "()Z"),
        Requirement.method("off-main client task-pump guard", "m_7245_", "()Z")
    );
    static final Requirement SOPHISTICATED_REGISTER_ITEM_SUBTYPES = Requirement.method(
        "Sophisticated Storage subtype registration",
        "registerItemSubtypes",
        "(Lmezz/jei/api/registration/ISubtypeRegistration;)V"
    );
    static final InvocationRequirement SOPHISTICATED_SUBTYPE_TABLE_INVOCATION =
        new InvocationRequirement(
            "registerItemSubtypes",
            "(Lmezz/jei/api/registration/ISubtypeRegistration;)V",
            "net/p3pp3rf1y/sophisticatedstorage/compat/recipeviewers/common/subtypes/SubtypeInterpreters",
            "getSubtypeInterpreters",
            "()Ljava/util/Map;"
        );
    /** Later Storage in Motion releases read their own subtype table instead of Sophisticated Storage's. */
    static final InvocationRequirement STORAGE_IN_MOTION_OWN_SUBTYPE_TABLE_INVOCATION =
        new InvocationRequirement(
            "registerItemSubtypes",
            "(Lmezz/jei/api/registration/ISubtypeRegistration;)V",
            "net/p3pp3rf1y/sophisticatedstorageinmotion/compat/recipeviewers/common/subtypes/SubtypeInterpreters",
            "getSubtypeInterpreters",
            "()Ljava/util/Map;"
        );
    static final Requirement THERMAL_REGISTER_RECIPES = Requirement.method(
        "Thermal Stirling Dynamo fuel compaction",
        "registerRecipes",
        "(Lmezz/jei/api/registration/IRecipeRegistration;)V"
    );
    static final InvocationRequirement THERMAL_ADD_RECIPES_INVOCATION = new InvocationRequirement(
        "registerRecipes",
        "(Lmezz/jei/api/registration/IRecipeRegistration;)V",
        "mezz/jei/api/registration/IRecipeRegistration",
        "addRecipes",
        "(Lmezz/jei/api/recipe/RecipeType;Ljava/util/List;)V"
    );
    static final Requirement THERMAL_STIRLING_CONSTRUCTOR = Requirement.method(
        "Thermal Stirling Dynamo fuel compaction",
        "<init>",
        "(Lnet/minecraft/resources/ResourceLocation;ILjava/util/List;Ljava/util/List;)V"
    );
    static final List<Requirement> THERMAL_FUEL_ACCESSORS = List.of(
        Requirement.method("", "getInputItems", "()Ljava/util/List;"),
        Requirement.method("", "getInputFluids", "()Ljava/util/List;"),
        Requirement.method("", "getEnergy", "()I")
    );
    static final Requirement GENERATOR_GALORE_REGISTER_LAMBDA = Requirement.method(
        "Generator Galore solid-fuel compaction",
        "lambda$registerRecipes$14",
        "(Lmezz/jei/api/registration/IRecipeRegistration;Ljava/util/List;Ljava/util/List;"
            + "Ljava/util/List;Ljava/util/List;Lnet/minecraft/resources/ResourceLocation;"
            + "Lcy/jdkdigital/generatorgalore/util/GeneratorObject;)V"
    );
    static final InvocationRequirement GENERATOR_GALORE_ADD_RECIPES_INVOCATION =
        new InvocationRequirement(
            GENERATOR_GALORE_REGISTER_LAMBDA.memberName(),
            GENERATOR_GALORE_REGISTER_LAMBDA.descriptor(),
            "mezz/jei/api/registration/IRecipeRegistration",
            "addRecipes",
            "(Lmezz/jei/api/recipe/RecipeType;Ljava/util/List;)V"
        );
    static final Requirement MEKANISM_REGISTER_RECIPES = Requirement.method(
        "Mekanism Nutritional Liquifier compaction",
        "register",
        "(Lmezz/jei/api/registration/IRecipeRegistration;"
            + "Lmekanism/client/jei/MekanismJEIRecipeType;Ljava/util/List;)V"
    );
    static final InvocationRequirement MEKANISM_ADD_RECIPES_INVOCATION = new InvocationRequirement(
        MEKANISM_REGISTER_RECIPES.memberName(),
        MEKANISM_REGISTER_RECIPES.descriptor(),
        "mezz/jei/api/registration/IRecipeRegistration",
        "addRecipes",
        "(Lmezz/jei/api/recipe/RecipeType;Ljava/util/List;)V"
    );
    static final InvocationRequirement MEKANISM_LIQUIFICATION_INVOCATION = new InvocationRequirement(
        "registerRecipes",
        "(Lmezz/jei/api/registration/IRecipeRegistration;)V",
        "mekanism/client/recipe_viewer/RecipeViewerUtils",
        "getLiquificationRecipes",
        "()Ljava/util/Map;"
    );
    static final Requirement GTCEU_REGISTER_RECIPES = Requirement.method(
        "GTCEu recipe registration batching",
        "registerRecipes",
        "(Lmezz/jei/api/registration/IRecipeRegistration;)V"
    );
    static final InvocationRequirement GTCEU_COPY_RECIPES_INVOCATION = new InvocationRequirement(
        GTCEU_REGISTER_RECIPES.memberName(),
        GTCEU_REGISTER_RECIPES.descriptor(),
        "java/util/List",
        "copyOf",
        "(Ljava/util/Collection;)Ljava/util/List;"
    );
    static final InvocationRequirement GTCEU_ADD_RECIPES_INVOCATION = new InvocationRequirement(
        GTCEU_REGISTER_RECIPES.memberName(),
        GTCEU_REGISTER_RECIPES.descriptor(),
        "mezz/jei/api/registration/IRecipeRegistration",
        "addRecipes",
        "(Lmezz/jei/api/recipe/RecipeType;Ljava/util/List;)V"
    );
    static final Requirement MINECOLONIES_REGISTER_RECIPES = Requirement.method(
        "MineColonies JEI tool scan caching",
        "registerRecipes",
        "(Lmezz/jei/api/registration/IRecipeRegistration;)V"
    );
    static final InvocationRequirement MINECOLONIES_FIND_TOOLS_INVOCATION = new InvocationRequirement(
        MINECOLONIES_REGISTER_RECIPES.memberName(),
        MINECOLONIES_REGISTER_RECIPES.descriptor(),
        "com/minecolonies/core/compatibility/jei/ToolRecipeCategory",
        "findRecipes",
        "()Ljava/util/List;"
    );
    static final Requirement MINECOLONIES_FIND_TOOLS = Requirement.method(
        "MineColonies JEI tool scan caching",
        "findTools",
        "()Ljava/util/List;"
    );
    static final Requirement MINECOLONIES_TRY_ADDING_TOOL = Requirement.method(
        "MineColonies JEI tool scan caching",
        "tryAddingToolWithLevel",
        "(Ljava/util/Map;Lcom/minecolonies/api/equipment/registry/EquipmentTypeEntry;"
            + "Lnet/minecraft/world/item/ItemStack;)V"
    );
    static final Requirement MINECOLONIES_CHECK_IS_EQUIPMENT = Requirement.method(
        "MineColonies JEI tool scan caching",
        "checkIsEquipment",
        "(Lnet/minecraft/world/item/ItemStack;)Z"
    );
    static final Requirement MINECOLONIES_GET_MINING_LEVEL = Requirement.method(
        "MineColonies JEI tool scan caching",
        "getMiningLevel",
        "(Lnet/minecraft/world/item/ItemStack;)I"
    );
    static final InvocationRequirement MINECOLONIES_LEVEL_RECHECK = new InvocationRequirement(
        MINECOLONIES_GET_MINING_LEVEL.memberName(),
        MINECOLONIES_GET_MINING_LEVEL.descriptor(),
        MINECOLONIES_EQUIPMENT_TYPE_CLASS.replace('.', '/'),
        MINECOLONIES_CHECK_IS_EQUIPMENT.memberName(),
        MINECOLONIES_CHECK_IS_EQUIPMENT.descriptor()
    );
    static final InvocationRequirement MINECOLONIES_CHECK_IS_EQUIPMENT_INVOCATION =
        new InvocationRequirement(
            MINECOLONIES_FIND_TOOLS.memberName(),
            MINECOLONIES_FIND_TOOLS.descriptor(),
            "com/minecolonies/api/equipment/registry/EquipmentTypeEntry",
            MINECOLONIES_CHECK_IS_EQUIPMENT.memberName(),
            MINECOLONIES_CHECK_IS_EQUIPMENT.descriptor()
        );
    static final InvocationRequirement MINECOLONIES_GET_MINING_LEVEL_INVOCATION =
        new InvocationRequirement(
            MINECOLONIES_TRY_ADDING_TOOL.memberName(),
            MINECOLONIES_TRY_ADDING_TOOL.descriptor(),
            "com/minecolonies/api/equipment/registry/EquipmentTypeEntry",
            MINECOLONIES_GET_MINING_LEVEL.memberName(),
            MINECOLONIES_GET_MINING_LEVEL.descriptor()
        );
    static final List<Requirement> MINECOLONIES_TWEAKS_EXTENSION_REQUIREMENTS = List.of(
        Requirement.method(
            "MineColonies JEI tool scan caching",
            "isCustomTool",
            "(Lnet/minecraft/world/item/ItemStack;)Z"
        ),
        Requirement.method(
            "MineColonies JEI tool scan caching",
            "getTagLevel",
            "(Lnet/minecraft/world/item/ItemStack;)I"
        ),
        Requirement.method(
            "MineColonies JEI tool scan caching",
            "getCustomLevel",
            "(Lnet/minecraft/world/item/ItemStack;)I"
        )
    );
    static final Requirement MINECOLONIES_TWEAKS_BLACKLIST = Requirement.method(
        "MineColonies JEI tool scan caching",
        "isInBlacklist",
        "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/resources/ResourceLocation;)Z"
    );
    static final Requirement TINKERS_REGISTER_RECIPES = Requirement.method(
        "Tinkers casting compaction",
        "registerRecipes",
        "(Lmezz/jei/api/registration/IRecipeRegistration;)V"
    );
    static final InvocationRequirement TINKERS_ADD_RECIPES_INVOCATION = new InvocationRequirement(
        TINKERS_REGISTER_RECIPES.memberName(),
        TINKERS_REGISTER_RECIPES.descriptor(),
        "mezz/jei/api/registration/IRecipeRegistration",
        "addRecipes",
        "(Lmezz/jei/api/recipe/RecipeType;Ljava/util/List;)V"
    );
    static final Requirement IRON_FURNACES_REGISTER_RECIPES = Requirement.method(
        "Iron Furnaces generator compaction",
        "registerRecipes",
        "(Lmezz/jei/api/registration/IRecipeRegistration;)V"
    );
    static final Requirement IRON_FURNACES_SET_RECIPE = Requirement.method(
        "Iron Furnaces generator compaction",
        "setRecipe",
        "(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;"
            + "Lironfurnaces/recipes/SimpleGeneratorRecipe;Lmezz/jei/api/recipe/IFocusGroup;)V"
    );
    static final InvocationRequirement IRON_FURNACES_ADD_RECIPES_INVOCATION = new InvocationRequirement(
        IRON_FURNACES_REGISTER_RECIPES.memberName(),
        IRON_FURNACES_REGISTER_RECIPES.descriptor(),
        "mezz/jei/api/registration/IRecipeRegistration",
        "addRecipes",
        "(Lmezz/jei/api/recipe/RecipeType;Ljava/util/List;)V"
    );

    static final Requirement GRINDSTONE_ENTRY_POINT = Requirement.method(
        "grindstone representative recipes",
        "getGrindstoneRecipes",
        "(Lmezz/jei/api/runtime/IIngredientManager;"
            + "Lmezz/jei/common/platform/IPlatformRecipeHelper;)Ljava/util/List;"
    );
    static final Requirement GRINDSTONE_MODERN_CAN_ENCHANT = Requirement.method(
        "",
        "canEnchant",
        "(Lmezz/jei/common/platform/IPlatformRecipeHelper;"
            + "Lnet/minecraft/world/item/ItemStack;"
            //? if neoforge {
            /*+ "Lnet/minecraft/core/Holder;"
            *///?} else {
            + "Lnet/minecraft/world/item/enchantment/Enchantment;"
            //?}
            + "Lnet/minecraft/resources/ResourceLocation;)Z"
    );
    /** NeoForge 1.21.1 JEI 19.54+ also passes an ingredient helper to the disenchant generator. */
    static final InvocationRequirement GRINDSTONE_MODERN_INVOCATION = new InvocationRequirement(
        "getDisenchantRecipes",
        "(Lmezz/jei/common/platform/IPlatformRecipeHelper;"
            //? if forge || >=26.1 {
            + "Lnet/minecraft/world/inventory/GrindstoneMenu;)Ljava/util/stream/Stream;",
            //?} else {
            /*+ "Lmezz/jei/common/platform/IPlatformIngredientHelper;"
            + "Lnet/minecraft/world/inventory/GrindstoneMenu;)Ljava/util/stream/Stream;",
            *///?}
        "mezz/jei/library/plugins/vanilla/grindstone/GrindstoneRecipeMaker",
        "canEnchant",
        "(Lmezz/jei/common/platform/IPlatformRecipeHelper;"
            + "Lnet/minecraft/world/item/ItemStack;"
            //? if neoforge {
            /*+ "Lnet/minecraft/core/Holder;"
            *///?} else {
            + "Lnet/minecraft/world/item/enchantment/Enchantment;"
            //?}
            + "Lnet/minecraft/resources/ResourceLocation;)Z"
    );
    static final List<InvocationRequirement> GRINDSTONE_LEGACY_INVOCATIONS = List.of(
        new InvocationRequirement(
            "getDisenchantRecipes",
            "(Lmezz/jei/common/platform/IPlatformRecipeHelper;"
                + "Lnet/minecraft/world/inventory/GrindstoneMenu;)Ljava/util/stream/Stream;",
            "mezz/jei/common/platform/IPlatformRecipeHelper",
            "isItemEnchantable",
            "(Lnet/minecraft/world/item/ItemStack;"
                + "Lnet/minecraft/world/item/enchantment/Enchantment;)Z"
        ),
        new InvocationRequirement(
            "getDisenchantRecipes",
            "(Lmezz/jei/common/platform/IPlatformRecipeHelper;)Ljava/util/stream/Stream;",
            "mezz/jei/common/platform/IPlatformRecipeHelper",
            "isItemEnchantable",
            "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Holder;)Z"
        ),
        // NeoForge 1.21.1 JEI 19.36-19.50.
        new InvocationRequirement(
            "getDisenchantRecipes",
            "(Lmezz/jei/common/platform/IPlatformRecipeHelper;"
                + "Lmezz/jei/common/platform/IPlatformIngredientHelper;"
                + "Lnet/minecraft/world/inventory/GrindstoneMenu;)Ljava/util/stream/Stream;",
            "mezz/jei/common/platform/IPlatformRecipeHelper",
            "isItemEnchantable",
            "(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/core/Holder;)Z"
        )
    );

    static final Map<String, Requirement> REQUIREMENTS = Map.ofEntries(
        Map.entry(MIXIN_PACKAGE + "IngredientFilterMixin", Requirement.method(
            "async ingredient filter",
            "<init>",
            "(Lmezz/jei/gui/filter/IFilterTextSource;"
                + "Lmezz/jei/common/config/IClientConfig;"
                + "Lmezz/jei/common/config/IIngredientFilterConfig;"
                + "Lmezz/jei/api/runtime/IIngredientManager;"
                + "Ljava/util/Comparator;"
                + "Ljava/util/List;"
                + "Lmezz/jei/api/helpers/IModIdHelper;"
                + "Lmezz/jei/api/runtime/IIngredientVisibility;"
                + "Lmezz/jei/api/helpers/IColorHelper;"
                + "Lmezz/jei/common/config/IClientToggleState;)V")),
        Map.entry(MIXIN_PACKAGE + "AnvilRecipeControlMixin", Requirement.method(
            "anvil recipe hiding",
            "getRepairRecipes",
            "(Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;"
                + "Lmezz/jei/api/ingredients/IIngredientHelper;)Ljava/util/stream/Stream;")),
        Map.entry(MIXIN_PACKAGE + "AnvilRecipeControlModernMixin", Requirement.method(
            "anvil recipe hiding",
            "getBookEnchantmentRecipes",
            "()Ljava/util/stream/Stream;")),
        Map.entry(ANVIL_REPRESENTATIVE_CONTEXT_MIXIN, ANVIL_REPRESENTATIVE_ENTRY_POINT),
        Map.entry(ANVIL_ENCHANTMENT_REPRESENTATIVE_MIXIN, ANVIL_REPRESENTATIVE_CAN_ENCHANT),
        Map.entry(MIXIN_PACKAGE + "FuelRecipeMakerMixin", Requirement.method(
            "fuel recipe compaction",
            "getFuelRecipes",
            //? if >=26.1 {
            /*"(Lmezz/jei/api/runtime/IIngredientManager;Lnet/minecraft/world/item/crafting/RecipeType;)Ljava/util/List;")),
            *///?} else {
            "(Lmezz/jei/api/runtime/IIngredientManager;)Ljava/util/List;")),
            //?}
        Map.entry(BREWING_INDEX_FORGE_MIXIN, Requirement.method(
            "indexed brewing lookup",
            "getNewPotions",
            "(Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;"
                + "Lmezz/jei/api/ingredients/IIngredientHelper;Ljava/util/Collection;"
                + "Ljava/util/Collection;Ljava/util/Collection;)Ljava/util/List;")),
        Map.entry(BREWING_INDEX_NEO_MIXIN, Requirement.method(
            "indexed brewing lookup",
            "getNewPotions",
            "(Lnet/minecraft/world/item/alchemy/PotionBrewing;"
                + "Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;"
                + "Lmezz/jei/api/ingredients/IIngredientHelper;Ljava/util/Collection;"
                + "Ljava/util/Collection;Ljava/util/Collection;)Ljava/util/List;")),
        Map.entry(FORGE_ANVIL_BATCH_MIXIN, Requirement.method(
            "batched hidden anvil updates",
            "setAnvilMenu",
            "(Lnet/minecraft/world/inventory/AnvilMenu;Lnet/minecraft/world/item/ItemStack;"
                + "Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/inventory/AnvilMenu;")),
        Map.entry(FORGE_GRINDSTONE_BATCH_MIXIN, Requirement.method(
            "batched hidden grindstone updates",
            "getGrindstoneResult",
            "(Lnet/minecraft/world/inventory/GrindstoneMenu;Lnet/minecraft/world/item/ItemStack;"
                + "Lnet/minecraft/world/item/ItemStack;)Lnet/minecraft/world/item/ItemStack;")),
        Map.entry(LEGACY_RECIPE_LAYOUT_MIXIN, Requirement.method(
            "legacy lazy recipe layouts",
            "createRecipeLayoutsWithButtons",
            "(Ljava/util/Set;Lmezz/jei/gui/recipes/lookups/IFocusedRecipes;"
                + "Lnet/minecraft/world/inventory/AbstractContainerMenu;Lnet/minecraft/world/entity/player/Player;)"
                + "Lmezz/jei/gui/recipes/layouts/IRecipeLayoutList;")),
        Map.entry(MIXIN_PACKAGE + "compat.irons.IronsSpellsArcaneAnvilMakerMixin", Requirement.method(
            "Iron's Spells Arcane Anvil compaction",
            "getRecipes")),
        Map.entry(MIXIN_PACKAGE + "compat.irons.IronsSpellsArcaneAnvilRecipeMixin", Requirement.method(
            "Iron's Spells Arcane Anvil compaction",
            "getRecipeItems")),
        Map.entry(GENERATOR_GALORE_PLUGIN_MIXIN, GENERATOR_GALORE_REGISTER_LAMBDA),
        Map.entry(MEKANISM_RECIPE_REGISTRY_MIXIN, MEKANISM_REGISTER_RECIPES),
        Map.entry(GTCEU_RECIPE_REGISTRATION_MIXIN, GTCEU_REGISTER_RECIPES),
        Map.entry(THERMAL_EXPANSION_PLUGIN_MIXIN, THERMAL_REGISTER_RECIPES),
        Map.entry(CELESTIAL_REINFORCE_MIXIN, Requirement.method(
            "Celestial Forge Item Reinforce caching",
            "input",
            "()Lnet/minecraft/world/item/crafting/Ingredient;")),
        Map.entry(ULTIMATE_CAR_BUILDER_MIXIN, Requirement.method(
            "Ultimate Car Mod workshop compaction",
            "getAllRecipes",
            "()Ljava/util/List;")),
        Map.entry(ULTIMATE_CAR_CATEGORY_MIXIN, Requirement.method(
            "Ultimate Car Mod workshop compaction",
            "setRecipe")),
        Map.entry(IRON_FURNACES_PLUGIN_MIXIN, IRON_FURNACES_REGISTER_RECIPES),
        Map.entry(IRON_FURNACES_CATEGORY_MIXIN, IRON_FURNACES_SET_RECIPE),
        Map.entry(SFM_FALLING_ANVIL_MIXIN, Requirement.method(
            "SFM Falling Anvil optimization",
            "setRecipeForFallingAnvilDisenchantRecipe",
            "(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;Lmezz/jei/api/recipe/IFocusGroup;"
                + "Ljava/util/List;)V")),
        Map.entry(JEED_EFFECT_CLICK_MIXIN, Requirement.method(
            "JEED startup effect click guard",
            "onClickedEffect",
            "(Lnet/minecraft/world/effect/MobEffectInstance;DDI)V")),
        Map.entry(EMBERS_PLUGIN_MIXIN, Requirement.method(
            "Embers Dawnstone Anvil compaction",
            "addRecipes")),
        Map.entry(EMBERS_CATEGORY_MIXIN, Requirement.method(
            "Embers Dawnstone Anvil compaction",
            "setRecipe")),
        Map.entry(MIXIN_PACKAGE + "compat.productivetrees.ProductiveTreesLogStrippingCategoryMixin", Requirement.method(
            "Productive Trees log-stripping tool caching",
            "setRecipe")),
        Map.entry(TINKERS_PLUGIN_MIXIN, TINKERS_REGISTER_RECIPES),
        Map.entry(MIXIN_PACKAGE + "RecipeManagerInternalCompactMixin", Requirement.method(
            "delayed recipe list compaction",
            "compact",
            "()V")),
        Map.entry(MIXIN_PACKAGE + "VanillaRecipesMixin", Requirement.field(
            "recipe ingredient pre-resolve",
            "recipeManager",
            null)),
        Map.entry(MIXIN_PACKAGE + "IngredientFilterModernMixin", Requirement.method(
            "async ingredient filter",
            "createElementSearch",
            "(Lmezz/jei/common/config/IClientConfig;"
                + "Lmezz/jei/gui/search/ElementPrefixParser;"
                + "Ljava/util/List;"
                + "Lmezz/jei/api/runtime/IIngredientManager;)"
                + "Lmezz/jei/gui/search/IElementSearch;")),
        Map.entry(MIXIN_PACKAGE + "ItemStackListFactoryMixin", Requirement.method(
            "creative tab skipping",
            "create")),
        Map.entry(MIXIN_PACKAGE + "JeiRecipesGuiGuardMixin", Requirement.method(
            "startup recipe GUI guard",
            "show",
            "(Ljava/util/List;)V")),
        Map.entry(MIXIN_PACKAGE + "JeiGuiBackgroundRenderGuardLegacyMixin", Requirement.method(
            "startup JEI background render guard",
            "onDrawBackgroundPost",
            "(Lnet/minecraft/client/gui/screens/Screen;"
                + "Lnet/minecraft/client/gui/GuiGraphics;)V")),
        Map.entry(MIXIN_PACKAGE + "JeiGuiBackgroundRenderGuardModernMixin", Requirement.method(
            "startup JEI background render guard",
            "onDrawBackgroundPost",
            "(Lnet/minecraft/client/gui/GuiGraphics;)V"))
    );
    static final Map<String, ConfigGate> CONFIG_GATES = Map.ofEntries(
        Map.entry(BREWING_INDEX_FORGE_MIXIN, new ConfigGate("jeiContent.indexedBrewingLookup", true)),
        Map.entry(BREWING_INDEX_NEO_MIXIN, new ConfigGate("jeiContent.indexedBrewingLookup", true)),
        Map.entry(FORGE_ANVIL_BATCH_MIXIN, new ConfigGate("jeiContent.skipRedundantMenuUpdates", true)),
        Map.entry(FORGE_GRINDSTONE_BATCH_MIXIN, new ConfigGate("jeiContent.skipRedundantMenuUpdates", true)),
        Map.entry(MENU_COMBINER_GUARD_MIXIN, new ConfigGate("jeiContent.skipRedundantMenuUpdates", true)),
        Map.entry(MENU_GRINDSTONE_GUARD_MIXIN, new ConfigGate("jeiContent.skipRedundantMenuUpdates", true)),
        Map.entry(LEGACY_RECIPE_LAYOUT_MIXIN, new ConfigGate("syncOptimizations.lazyRecipeLayouts", true)),
        Map.entry(GTCEU_RECIPE_REGISTRATION_MIXIN, new ConfigGate("syncOptimizations.batchGtceuRecipeRegistration", true)),
        Map.entry(MINECOLONIES_JEI_PLUGIN_MIXIN, new ConfigGate("syncOptimizations.cacheMineColoniesToolScan", true)),
        Map.entry(MINECOLONIES_EQUIPMENT_TYPE_MIXIN, new ConfigGate("syncOptimizations.cacheMineColoniesToolScan", true)),
        Map.entry(MINECOLONIES_ATTRIBUTE_MODIFIERS_MIXIN, new ConfigGate("syncOptimizations.fixMineColoniesAttributeModifiers", true)),
        Map.entry(MINECOLONIES_TWEAKS_EXTENSION_MIXIN, new ConfigGate("syncOptimizations.cacheMineColoniesToolScan", true)),
        Map.entry(MINECOLONIES_TWEAKS_TAGS_MIXIN, new ConfigGate("syncOptimizations.cacheMineColoniesToolScan", true)),
        Map.entry(IRONS_SPELLS_MAKER_MIXIN, new ConfigGate("jeiContent.compactIronsSpellsImbuing", true)),
        Map.entry(IRONS_SPELLS_RECIPE_MIXIN, new ConfigGate("jeiContent.compactIronsSpellsImbuing", true)),
        Map.entry(MIXIN_PACKAGE + "VanillaRecipesMixin", new ConfigGate("async.parallelVanillaRecipes", false))
    );

    record AtomicFeature(
        String name,
        List<TargetRequirement> targets,
        List<InvocationTargetRequirement> invocations
    ) {
        AtomicFeature(String name, List<TargetRequirement> targets) {
            this(name, targets, List.of());
        }
    }

    record ConfigGate(String key, boolean defaultValue) {
    }

    record TargetRequirement(String className, List<Requirement> requirements) {
    }

    record InvocationTargetRequirement(
        String className,
        InvocationRequirement requirement,
        int expectedCount
    ) {
        InvocationTargetRequirement(String className, InvocationRequirement requirement) {
            this(className, requirement, 0);
        }
    }

    record InvocationRequirement(
        String enclosingMethod,
        String enclosingDescriptor,
        String owner,
        String invokedMethod,
        String invokedDescriptor
    ) {
        boolean isPresentIn(ClassNode target) {
            return countIn(target) > 0;
        }

        int countIn(ClassNode target) {
            int count = 0;
            for (MethodNode method : target.methods) {
                if (!enclosingMethod.equals(method.name) || !enclosingDescriptor.equals(method.desc)) {
                    continue;
                }
                for (AbstractInsnNode instruction = method.instructions.getFirst();
                     instruction != null;
                     instruction = instruction.getNext()) {
                    if (matches(instruction)) {
                        count++;
                    }
                }
            }
            return count;
        }

        boolean matches(AbstractInsnNode instruction) {
            return instruction instanceof MethodInsnNode invocation
                && owner.equals(invocation.owner)
                && invokedMethod.equals(invocation.name)
                && invokedDescriptor.equals(invocation.desc);
        }

        String describe() {
            return "invocation " + owner + '.' + invokedMethod + invokedDescriptor
                + " in " + enclosingMethod + enclosingDescriptor;
        }
    }

    record Requirement(String feature, String memberName, String descriptor, boolean isField) {
        /** JVM descriptors never contain this character, so it can join alternative descriptors. */
        private static final String DESCRIPTOR_SEPARATOR = "|";

        static Requirement method(String feature, String name, String descriptor) {
            return new Requirement(feature, name, descriptor, false);
        }

        /** A null descriptor matches on name alone, for methods whose shape differs across JEI versions. */
        static Requirement method(String feature, String name) {
            return new Requirement(feature, name, null, false);
        }

        /** Matches a method with any one of the listed exact descriptors. */
        static Requirement methodAnyOf(String feature, String name, String... descriptors) {
            return new Requirement(feature, name, String.join(DESCRIPTOR_SEPARATOR, descriptors), false);
        }

        /** A null descriptor matches on name alone, for members whose type is remapped at runtime. */
        static Requirement field(String feature, String name, String descriptor) {
            return new Requirement(feature, name, descriptor, true);
        }

        boolean isPresentIn(ClassNode target) {
            if (isField) {
                for (FieldNode field : target.fields) {
                    if (memberName.equals(field.name) && (descriptor == null || descriptor.equals(field.desc))) {
                        return true;
                    }
                }
                return false;
            }
            for (MethodNode method : target.methods) {
                if (memberName.equals(method.name) && matchesDescriptor(method.desc)) {
                    return true;
                }
            }
            return false;
        }

        private boolean matchesDescriptor(String candidate) {
            if (descriptor == null) {
                return true;
            }
            for (String alternative : descriptor.split(java.util.regex.Pattern.quote(DESCRIPTOR_SEPARATOR), -1)) {
                if (alternative.equals(candidate)) {
                    return true;
                }
            }
            return false;
        }

        String describe() {
            return (isField ? "field " : "method ") + memberName + (descriptor == null ? "" : descriptor);
        }
    }
}

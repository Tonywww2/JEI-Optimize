package com.tonywww.jeioptimize.platform.jei.selection;

import java.util.List;
import java.util.Map;

import static com.tonywww.jeioptimize.platform.jei.selection.MixinRequirements.*;

/** Mixins in one feature group are enabled together only when every dependency matches. */
final class MixinFeatureGroups {
    private MixinFeatureGroups() {
    }

    private static final AtomicFeature ANVIL_REPRESENTATIVE_FEATURE = new AtomicFeature(
        "anvil representative recipes",
        List.of(
            new TargetRequirement(
                ANVIL_RECIPE_MAKER_CLASS,
                List.of(ANVIL_REPRESENTATIVE_ENTRY_POINT)
            ),
            new TargetRequirement(
                ANVIL_ENCHANTMENT_DATA_CLASS,
                List.of(ANVIL_REPRESENTATIVE_CAN_ENCHANT)
            )
        )
    );
    private static final AtomicFeature STORAGE_IN_MOTION_SUBTYPE_FEATURE = new AtomicFeature(
        "Storage in Motion duplicate subtype registration guard",
        List.of(
            new TargetRequirement(
                SOPHISTICATED_STORAGE_JEI_PLUGIN_CLASS,
                List.of(SOPHISTICATED_REGISTER_ITEM_SUBTYPES)
            ),
            new TargetRequirement(
                STORAGE_IN_MOTION_JEI_PLUGIN_CLASS,
                List.of(SOPHISTICATED_REGISTER_ITEM_SUBTYPES)
            )
        ),
        List.of(
            new InvocationTargetRequirement(
                SOPHISTICATED_STORAGE_JEI_PLUGIN_CLASS,
                SOPHISTICATED_SUBTYPE_TABLE_INVOCATION,
                1
            ),
            new InvocationTargetRequirement(
                STORAGE_IN_MOTION_JEI_PLUGIN_CLASS,
                SOPHISTICATED_SUBTYPE_TABLE_INVOCATION,
                1
            )
        )
    );
    private static final AtomicFeature CELESTIAL_REINFORCE_FEATURE = new AtomicFeature(
        "Celestial Forge Item Reinforce caching",
        List.of(new TargetRequirement(
            "com.xiaoyue.celestial_forge.compat.ReinforceRecipeWrapper",
            List.of(
                Requirement.method("", "input", "()Lnet/minecraft/world/item/crafting/Ingredient;"),
                Requirement.method("", "result", "()Lnet/minecraft/world/item/crafting/Ingredient;")
            )
        ))
    );
    private static final AtomicFeature ULTIMATE_CAR_FEATURE = new AtomicFeature(
        "Ultimate Car Mod workshop compaction",
        List.of(
            new TargetRequirement(
                "de.maxhenkel.car.integration.jei.CarRecipeBuilder",
                List.of(Requirement.method("", "getAllRecipes", "()Ljava/util/List;"))
            ),
            new TargetRequirement(
                "de.maxhenkel.car.integration.jei.CarRecipeCategory",
                List.of(Requirement.method("", "setRecipe"))
            )
        )
    );
    static final AtomicFeature IRONS_SPELLS_FEATURE = new AtomicFeature(
        "Iron's Spells Arcane Anvil compaction",
        List.of(
            new TargetRequirement("io.redspace.ironsspellbooks.jei.ArcaneAnvilRecipeMaker", List.of(
                Requirement.method("", "getRecipes", "(Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;"
                    + "Lio/redspace/ironsspellbooks/jei/JeiPlugin$ItemFinder;)Ljava/util/List;")
            )),
            new TargetRequirement(IRONS_SPELLS_RECIPE_CLASS, List.of(
                Requirement.method("", "getRecipeItems", "()Lio/redspace/ironsspellbooks/jei/ArcaneAnvilJeiRecipe$Tuple;"),
                Requirement.field("", "leftItem", "Lnet/minecraft/world/item/Item;"),
                Requirement.field("", "rightItem", "Lnet/minecraft/world/item/Item;")
            )),
            new TargetRequirement(IRONS_SPELLS_RECIPE_CLASS + "$Tuple", List.of(
                Requirement.method("", "<init>", "(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V")
            )),
            new TargetRequirement("io.redspace.ironsspellbooks.api.registry.SpellRegistry", List.of(
                Requirement.method("", "getEnabledSpells", "()Ljava/util/List;")
            )),
            new TargetRequirement("io.redspace.ironsspellbooks.api.spells.AbstractSpell", List.of(
                Requirement.method("", "getSpellId", "()Ljava/lang/String;"),
                Requirement.method("", "getMinLevel", "()I"),
                Requirement.method("", "getMaxLevel", "()I")
            )),
            new TargetRequirement("io.redspace.ironsspellbooks.api.spells.ISpellContainer", List.of(
                Requirement.method("", "createScrollContainer", "(Lio/redspace/ironsspellbooks/api/spells/AbstractSpell;"
                    + "ILnet/minecraft/world/item/ItemStack;)Lio/redspace/ironsspellbooks/api/spells/ISpellContainer;")
            )),
            new TargetRequirement("io.redspace.ironsspellbooks.registries.ItemRegistry", List.of(
                Requirement.field("", "SCROLL", null)
            ))
        )
    );
    private static final AtomicFeature IRON_FURNACES_FEATURE = new AtomicFeature(
        "Iron Furnaces generator compaction",
        List.of(
            new TargetRequirement(
                "ironfurnaces.jei.IronFurnacesJEIPlugin",
                List.of(IRON_FURNACES_REGISTER_RECIPES)
            ),
            new TargetRequirement(
                "ironfurnaces.jei.RecipeCategoryGeneratorRegular",
                List.of(IRON_FURNACES_SET_RECIPE)
            ),
            new TargetRequirement(
                "ironfurnaces.jei.RecipeCategoryGeneratorSmoking",
                List.of(IRON_FURNACES_SET_RECIPE)
            ),
            new TargetRequirement(
                "ironfurnaces.recipes.SimpleGeneratorRecipe",
                List.of(
                    Requirement.method("", "<init>", "(ILnet/minecraft/world/item/ItemStack;)V"),
                    Requirement.method("", "getEnergy", "()I"),
                    Requirement.method(
                        "", "getIngredient", "()Lnet/minecraft/world/item/ItemStack;")
                )
            )
        ),
        List.of(new InvocationTargetRequirement(
            "ironfurnaces.jei.IronFurnacesJEIPlugin",
            IRON_FURNACES_ADD_RECIPES_INVOCATION
        ))
    );
    private static final AtomicFeature GENERATOR_GALORE_FEATURE = new AtomicFeature(
        "Generator Galore solid-fuel compaction",
        List.of(
            new TargetRequirement(
                "cy.jdkdigital.generatorgalore.integrations.JeiPlugin",
                List.of(GENERATOR_GALORE_REGISTER_LAMBDA)
            ),
            new TargetRequirement(
                "cy.jdkdigital.generatorgalore.common.recipe.SolidFuelRecipe",
                List.of(
                    Requirement.method(
                        "",
                        "<init>",
                        "(Lnet/minecraft/resources/ResourceLocation;Ljava/util/List;"
                            + "Lnet/minecraft/world/item/crafting/Ingredient;FI)V"
                    ),
                    Requirement.method("", "id", "()Lnet/minecraft/resources/ResourceLocation;"),
                    Requirement.method("", "fuels", "()Ljava/util/List;"),
                    Requirement.method(
                        "", "generator", "()Lnet/minecraft/world/item/crafting/Ingredient;"),
                    Requirement.method("", "rate", "()F"),
                    Requirement.method("", "burnTime", "()I")
                )
            )
        ),
        List.of(new InvocationTargetRequirement(
            "cy.jdkdigital.generatorgalore.integrations.JeiPlugin",
            GENERATOR_GALORE_ADD_RECIPES_INVOCATION
        ))
    );
    static final AtomicFeature MEKANISM_NUTRITIONAL_FEATURE = new AtomicFeature(
        "Mekanism Nutritional Liquifier compaction",
        List.of(
            new TargetRequirement(
                "mekanism.client.jei.RecipeRegistryHelper",
                List.of(MEKANISM_REGISTER_RECIPES)
            ),
            new TargetRequirement(
                "mekanism.common.recipe.impl.NutritionalLiquifierIRecipe",
                List.of(Requirement.method(
                    "",
                    "<init>",
                    "(Lnet/minecraft/world/item/Item;Lmekanism/api/recipes/ingredients/ItemStackIngredient;"
                        + "Lnet/minecraftforge/fluids/FluidStack;)V"
                ))
            ),
            new TargetRequirement(
                "mekanism.api.recipes.ItemStackToFluidRecipe",
                List.of(
                    Requirement.method(
                        "", "getInput", "()Lmekanism/api/recipes/ingredients/ItemStackIngredient;"),
                    Requirement.method("", "getOutputDefinition", "()Ljava/util/List;")
                )
            ),
            new TargetRequirement(
                "mekanism.api.recipes.ingredients.InputIngredient",
                List.of(Requirement.method("", "getRepresentations", "()Ljava/util/List;"))
            ),
            new TargetRequirement(
                "mekanism.api.recipes.ingredients.creator.IngredientCreatorAccess",
                List.of(Requirement.method(
                    "",
                    "item",
                    "()Lmekanism/api/recipes/ingredients/creator/IItemStackIngredientCreator;"
                ))
            ),
            new TargetRequirement(
                "mekanism.api.recipes.ingredients.creator.IItemStackIngredientCreator",
                List.of(Requirement.method(
                    "",
                    "from",
                    "(Lnet/minecraft/world/item/crafting/Ingredient;I)"
                        + "Lmekanism/api/recipes/ingredients/ItemStackIngredient;"
                ))
            ),
            new TargetRequirement(
                "net.minecraftforge.fluids.FluidStack",
                List.of(
                    Requirement.method("", "getFluid", "()Lnet/minecraft/world/level/material/Fluid;"),
                    Requirement.method("", "getAmount", "()I")
                )
            )
        ),
        List.of(new InvocationTargetRequirement(
            "mekanism.client.jei.RecipeRegistryHelper",
            MEKANISM_ADD_RECIPES_INVOCATION
        ))
    );
    static final AtomicFeature MEKANISM_LIQUIFICATION_FEATURE = new AtomicFeature(
        "Mekanism Nutritional Liquifier compaction",
        List.of(
            new TargetRequirement(
                "mekanism.common.recipe.impl.NutritionalLiquifierIRecipe",
                List.of(Requirement.method(
                    "",
                    "<init>",
                    "(Lmekanism/api/recipes/ingredients/ItemStackIngredient;"
                        + "Lnet/neoforged/neoforge/fluids/FluidStack;Lnet/minecraft/world/item/ItemStack;)V"
                ))
            ),
            new TargetRequirement(
                "mekanism.api.recipes.basic.BasicItemStackToFluidOptionalItemRecipe",
                List.of(
                    Requirement.method(
                        "", "getInput", "()Lmekanism/api/recipes/ingredients/ItemStackIngredient;"),
                    Requirement.method(
                        "",
                        "getOutputRaw",
                        "()Lmekanism/api/recipes/ItemStackToFluidOptionalItemRecipe$FluidOptionalItemOutput;"
                    )
                )
            ),
            new TargetRequirement(
                "mekanism.api.recipes.ItemStackToFluidOptionalItemRecipe$FluidOptionalItemOutput",
                List.of(
                    Requirement.method("", "fluid", "()Lnet/neoforged/neoforge/fluids/FluidStack;"),
                    Requirement.method("", "optionalItem", "()Lnet/minecraft/world/item/ItemStack;")
                )
            ),
            new TargetRequirement(
                "mekanism.api.recipes.ingredients.InputIngredient",
                List.of(Requirement.method("", "getRepresentations", "()Ljava/util/List;"))
            ),
            new TargetRequirement(
                "mekanism.api.recipes.ingredients.creator.IngredientCreatorAccess",
                List.of(Requirement.method(
                    "",
                    "item",
                    "()Lmekanism/api/recipes/ingredients/creator/IItemStackIngredientCreator;"
                ))
            ),
            new TargetRequirement(
                "mekanism.api.recipes.ingredients.creator.IItemStackIngredientCreator",
                List.of(Requirement.method(
                    "",
                    "from",
                    "(Lnet/minecraft/world/item/crafting/Ingredient;I)"
                        + "Lmekanism/api/recipes/ingredients/ItemStackIngredient;"
                ))
            )
        ),
        List.of(new InvocationTargetRequirement(
            MEKANISM_JEI_PLUGIN_CLASS,
            MEKANISM_LIQUIFICATION_INVOCATION,
            1
        ))
    );
    private static final AtomicFeature GTCEU_RECIPE_REGISTRATION_FEATURE = new AtomicFeature(
        "GTCEu recipe registration batching",
        List.of(new TargetRequirement(
            GTCEU_RECIPE_CATEGORY_CLASS,
            List.of(GTCEU_REGISTER_RECIPES)
        )),
        List.of(
            new InvocationTargetRequirement(
                GTCEU_RECIPE_CATEGORY_CLASS,
                GTCEU_COPY_RECIPES_INVOCATION,
                1
            ),
            new InvocationTargetRequirement(
                GTCEU_RECIPE_CATEGORY_CLASS,
                GTCEU_ADD_RECIPES_INVOCATION,
                1
            )
        )
    );
    static final AtomicFeature MINECOLONIES_TOOL_SCAN_FEATURE = new AtomicFeature(
        "MineColonies JEI tool scan caching",
        List.of(
            new TargetRequirement(
                MINECOLONIES_JEI_PLUGIN_CLASS,
                List.of(MINECOLONIES_REGISTER_RECIPES)
            ),
            new TargetRequirement(
                MINECOLONIES_TOOLS_ANALYZER_CLASS,
                List.of(MINECOLONIES_FIND_TOOLS, MINECOLONIES_TRY_ADDING_TOOL)
            ),
            new TargetRequirement(
                MINECOLONIES_EQUIPMENT_TYPE_CLASS,
                List.of(MINECOLONIES_CHECK_IS_EQUIPMENT, MINECOLONIES_GET_MINING_LEVEL)
            )
        ),
        List.of(
            new InvocationTargetRequirement(
                MINECOLONIES_JEI_PLUGIN_CLASS,
                MINECOLONIES_FIND_TOOLS_INVOCATION,
                1
            ),
            new InvocationTargetRequirement(
                MINECOLONIES_TOOLS_ANALYZER_CLASS,
                MINECOLONIES_CHECK_IS_EQUIPMENT_INVOCATION,
                1
            ),
            new InvocationTargetRequirement(
                MINECOLONIES_TOOLS_ANALYZER_CLASS,
                MINECOLONIES_GET_MINING_LEVEL_INVOCATION,
                1
            )
        )
    );
    static final AtomicFeature MINECOLONIES_TWEAKS_FEATURE = new AtomicFeature(
        "MineColonies Tweaks empty tool rule bypass",
        java.util.stream.Stream.concat(
            MINECOLONIES_TOOL_SCAN_FEATURE.targets().stream(),
            java.util.stream.Stream.of(
                new TargetRequirement(MINECOLONIES_TWEAKS_EXTENSION_CLASS, MINECOLONIES_TWEAKS_EXTENSION_REQUIREMENTS),
                new TargetRequirement(MINECOLONIES_TWEAKS_TAGS_CLASS, List.of(MINECOLONIES_TWEAKS_BLACKLIST))
            )
        ).toList(),
        MINECOLONIES_TOOL_SCAN_FEATURE.invocations()
    );
    static final String TINKERS_PLUGIN = "slimeknights.tconstruct.plugin.jei.JEIPlugin";
    static final String TINKERS_CASTING_RECIPE = "slimeknights.tconstruct.library.recipe.casting.DisplayCastingRecipe";
    static final AtomicFeature TINKERS_CASTING_FEATURE = new AtomicFeature(
        "Tinkers casting compaction",
        List.of(
            new TargetRequirement(
                TINKERS_PLUGIN,
                List.of(TINKERS_REGISTER_RECIPES)
            ),
            new TargetRequirement(
                TINKERS_CASTING_RECIPE,
                List.of(
                    Requirement.method(
                        "",
                        "<init>",
                        "(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/world/item/crafting/RecipeType;"
                            + "Ljava/util/List;Ljava/util/List;Ljava/util/List;IZ)V"
                    ),
                    Requirement.method("", "getRecipeId", "()Lnet/minecraft/resources/ResourceLocation;"),
                    Requirement.method("", "getType", "()Lnet/minecraft/world/item/crafting/RecipeType;"),
                    Requirement.method("", "getCastItems", "()Ljava/util/List;"),
                    Requirement.method("", "getFluids", "()Ljava/util/List;"),
                    Requirement.method("", "getOutputs", "()Ljava/util/List;"),
                    Requirement.method("", "getCoolingTime", "()I"),
                    Requirement.method("", "isConsumed", "()Z")
                )
            ),
            new TargetRequirement(
                "mezz.jei.api.forge.ForgeTypes",
                List.of(Requirement.field(
                    "", "FLUID_STACK", "Lmezz/jei/api/ingredients/IIngredientTypeWithSubtypes;"))
            ),
            new TargetRequirement(
                "net.minecraftforge.fluids.FluidStack",
                List.of(
                    Requirement.method("", "getAmount", "()I"),
                    Requirement.method("", "getTag", "()Lnet/minecraft/nbt/CompoundTag;")
                )
            )
        ),
        List.of(new InvocationTargetRequirement(
            TINKERS_PLUGIN,
            TINKERS_ADD_RECIPES_INVOCATION
        ))
    );
    static final String THERMAL_EXPANSION_PLUGIN = "cofh.thermal.expansion.compat.jei.TExpJeiPlugin";
    static final AtomicFeature THERMAL_STIRLING_FEATURE = new AtomicFeature(
        "Thermal Stirling Dynamo fuel compaction",
        List.of(
            new TargetRequirement(
                THERMAL_EXPANSION_PLUGIN,
                List.of(THERMAL_REGISTER_RECIPES)
            ),
            new TargetRequirement(
                "cofh.thermal.core.util.recipes.dynamo.StirlingFuel",
                List.of(THERMAL_STIRLING_CONSTRUCTOR)
            ),
            new TargetRequirement(
                "cofh.thermal.lib.util.recipes.ThermalFuel",
                THERMAL_FUEL_ACCESSORS
            )
        ),
        List.of(new InvocationTargetRequirement(
            THERMAL_EXPANSION_PLUGIN,
            THERMAL_ADD_RECIPES_INVOCATION
        ))
    );
    private static final AtomicFeature EMBERS_DAWNSTONE_ANVIL_FEATURE = new AtomicFeature(
        "Embers Dawnstone Anvil compaction",
        List.of(
            new TargetRequirement(
                "com.rekindled.embers.compat.jei.JEIPlugin",
                List.of(Requirement.method("", "addRecipes"))
            ),
            new TargetRequirement(
                "com.rekindled.embers.compat.jei.DawnstoneAnvilCategory",
                List.of(Requirement.method("", "setRecipe"))
            ),
            new TargetRequirement(
                "com.rekindled.embers.recipe.AnvilDisplayRecipe",
                List.of(
                    Requirement.method(
                        "",
                        "<init>",
                        "(Lnet/minecraft/resources/ResourceLocation;Ljava/util/List;Ljava/util/List;"
                            + "Lnet/minecraft/world/item/crafting/Ingredient;)V"
                    ),
                    Requirement.field("", "id", "Lnet/minecraft/resources/ResourceLocation;"),
                    Requirement.field("", "outputs", "Ljava/util/List;"),
                    Requirement.field("", "inputs", "Ljava/util/List;"),
                    Requirement.field("", "ingredient", "Lnet/minecraft/world/item/crafting/Ingredient;")
                )
            )
        )
    );
    private static final AtomicFeature SFM_FALLING_ANVIL_FEATURE = new AtomicFeature(
        "SFM Falling Anvil optimization",
        List.of(
            new TargetRequirement(
                "ca.teamdman.sfm.client.jei.FallingAnvilJEICategory",
                List.of(Requirement.method(
                    "",
                    "setRecipeForFallingAnvilDisenchantRecipe",
                    "(Lmezz/jei/api/gui/builder/IRecipeLayoutBuilder;Lmezz/jei/api/recipe/IFocusGroup;"
                        + "Ljava/util/List;)V"
                ))
            ),
            new TargetRequirement(
                "ca.teamdman.sfm.common.enchantment.SFMEnchantmentKey",
                List.of(Requirement.method(
                    "",
                    "canEnchant",
                    "(Lnet/minecraft/world/item/ItemStack;)Z"
                ))
            )
        )
    );
    private static final AtomicFeature JEED_EFFECT_CLICK_FEATURE = new AtomicFeature(
        "JEED startup effect click guard",
        List.of(new TargetRequirement(
            "net.mehvahdjukaar.jeed.plugin.jei.JEIPlugin",
            List.of(
                Requirement.method(
                    "",
                    "onClickedEffect",
                    "(Lnet/minecraft/world/effect/MobEffectInstance;DDI)V"
                ),
                Requirement.field("", "JEI_HELPERS", "Lmezz/jei/api/helpers/IJeiHelpers;"),
                Requirement.field("", "JEI_RUNTIME", "Lmezz/jei/api/runtime/IJeiRuntime;")
            )
        ))
    );
    private static final AtomicFeature BREWING_INDEX_FORGE_FEATURE = new AtomicFeature(
        "indexed brewing lookup",
        List.of(new TargetRequirement(
            "mezz.jei.library.util.BrewingRecipeMakerCommon",
            List.of(Requirement.method(
                "",
                "getNewPotions",
                "(Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;"
                    + "Lmezz/jei/api/ingredients/IIngredientHelper;Ljava/util/Collection;"
                    + "Ljava/util/Collection;Ljava/util/Collection;)Ljava/util/List;"
            ))
        ))
    );
    private static final AtomicFeature BREWING_INDEX_NEO_FEATURE = new AtomicFeature(
        "indexed brewing lookup",
        List.of(new TargetRequirement(
            "mezz.jei.library.util.BrewingRecipeMakerCommon",
            List.of(Requirement.method(
                "",
                "getNewPotions",
                "(Lnet/minecraft/world/item/alchemy/PotionBrewing;"
                    + "Lmezz/jei/api/recipe/vanilla/IVanillaRecipeFactory;"
                    + "Lmezz/jei/api/ingredients/IIngredientHelper;Ljava/util/Collection;"
                    + "Ljava/util/Collection;Ljava/util/Collection;)Ljava/util/List;"
            ))
        ))
    );
    private static final AtomicFeature FORGE_MENU_BATCH_FEATURE = new AtomicFeature(
        "batched hidden menu updates",
        List.of(
            new TargetRequirement(
                "mezz.jei.library.plugins.vanilla.anvil.AnvilHelper",
                List.of(Requirement.method("", "setAnvilMenu"))
            ),
            new TargetRequirement(
                "mezz.jei.forge.platform.RecipeHelper",
                List.of(Requirement.method("", "getGrindstoneResult"))
            ),
            new TargetRequirement(
                "net.minecraft.world.inventory.ItemCombinerMenu",
                List.of(Requirement.method(
                    "",
                    "slotsChanged",
                    "(Lnet/minecraft/world/Container;)V"
                ))
            ),
            new TargetRequirement(
                "net.minecraft.world.inventory.GrindstoneMenu",
                List.of(Requirement.method(
                    "",
                    "slotsChanged",
                    "(Lnet/minecraft/world/Container;)V"
                ))
            )
        )
    );
    private static final AtomicFeature MODERN_INGREDIENT_FILTER_FEATURE = new AtomicFeature(
        "async ingredient filter",
        List.of(
            new TargetRequirement(
                "mezz.jei.gui.ingredients.IngredientFilter",
                List.of(Requirement.method(
                    "",
                    "createElementSearch",
                    "(Lmezz/jei/common/config/IClientConfig;"
                        + "Lmezz/jei/gui/search/ElementPrefixParser;"
                        + "Ljava/util/List;"
                        + "Lmezz/jei/api/runtime/IIngredientManager;)"
                        + "Lmezz/jei/gui/search/IElementSearch;"
                ))
            )
        )
    );
    static final Map<String, AtomicFeature> ATOMIC_FEATURES = Map.ofEntries(
        Map.entry(ANVIL_REPRESENTATIVE_CONTEXT_MIXIN, ANVIL_REPRESENTATIVE_FEATURE),
        Map.entry(ANVIL_ENCHANTMENT_REPRESENTATIVE_MIXIN, ANVIL_REPRESENTATIVE_FEATURE),
        Map.entry(CELESTIAL_REINFORCE_MIXIN, CELESTIAL_REINFORCE_FEATURE),
        Map.entry(ULTIMATE_CAR_BUILDER_MIXIN, ULTIMATE_CAR_FEATURE),
        Map.entry(ULTIMATE_CAR_CATEGORY_MIXIN, ULTIMATE_CAR_FEATURE),
        Map.entry(GENERATOR_GALORE_PLUGIN_MIXIN, GENERATOR_GALORE_FEATURE),
        Map.entry(IRON_FURNACES_PLUGIN_MIXIN, IRON_FURNACES_FEATURE),
        Map.entry(IRON_FURNACES_CATEGORY_MIXIN, IRON_FURNACES_FEATURE),
        Map.entry(IRONS_SPELLS_MAKER_MIXIN, IRONS_SPELLS_FEATURE),
        Map.entry(IRONS_SPELLS_RECIPE_MIXIN, IRONS_SPELLS_FEATURE),
        Map.entry(MEKANISM_RECIPE_REGISTRY_MIXIN, MEKANISM_NUTRITIONAL_FEATURE),
        Map.entry(GTCEU_RECIPE_REGISTRATION_MIXIN, GTCEU_RECIPE_REGISTRATION_FEATURE),
        Map.entry(MINECOLONIES_JEI_PLUGIN_MIXIN, MINECOLONIES_TOOL_SCAN_FEATURE),
        Map.entry(MINECOLONIES_EQUIPMENT_TYPE_MIXIN, MINECOLONIES_TOOL_SCAN_FEATURE),
        Map.entry(MINECOLONIES_TWEAKS_EXTENSION_MIXIN, MINECOLONIES_TWEAKS_FEATURE),
        Map.entry(MINECOLONIES_TWEAKS_TAGS_MIXIN, MINECOLONIES_TWEAKS_FEATURE),
        Map.entry(THERMAL_EXPANSION_PLUGIN_MIXIN, THERMAL_STIRLING_FEATURE),
        Map.entry(TINKERS_PLUGIN_MIXIN, TINKERS_CASTING_FEATURE),
        Map.entry(EMBERS_PLUGIN_MIXIN, EMBERS_DAWNSTONE_ANVIL_FEATURE),
        Map.entry(EMBERS_CATEGORY_MIXIN, EMBERS_DAWNSTONE_ANVIL_FEATURE),
        Map.entry(SFM_FALLING_ANVIL_MIXIN, SFM_FALLING_ANVIL_FEATURE),
        Map.entry(STORAGE_IN_MOTION_SUBTYPE_MIXIN, STORAGE_IN_MOTION_SUBTYPE_FEATURE),
        Map.entry(JEED_EFFECT_CLICK_MIXIN, JEED_EFFECT_CLICK_FEATURE),
        Map.entry(BREWING_INDEX_FORGE_MIXIN, BREWING_INDEX_FORGE_FEATURE),
        Map.entry(BREWING_INDEX_NEO_MIXIN, BREWING_INDEX_NEO_FEATURE),
        Map.entry(FORGE_ANVIL_BATCH_MIXIN, FORGE_MENU_BATCH_FEATURE),
        Map.entry(FORGE_GRINDSTONE_BATCH_MIXIN, FORGE_MENU_BATCH_FEATURE),
        Map.entry(MENU_COMBINER_GUARD_MIXIN, FORGE_MENU_BATCH_FEATURE),
        Map.entry(MENU_GRINDSTONE_GUARD_MIXIN, FORGE_MENU_BATCH_FEATURE),
        Map.entry(MIXIN_PACKAGE + "IngredientFilterModernMixin", MODERN_INGREDIENT_FILTER_FEATURE)
    );
}

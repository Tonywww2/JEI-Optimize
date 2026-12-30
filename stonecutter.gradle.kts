plugins {
    id("dev.kikugie.stonecutter")
}

stonecutter active "1.20.1-forge"

stonecutter parameters {
    val loader = current.project.substringAfterLast('-')
    constants {
        match(loader, "forge", "neoforge")
    }
    replacements {
        string(eval(current.version, ">=26.1")) {
            replace("ResourceLocation", "Identifier")
            replace("GuiGraphics", "GuiGraphicsExtractor")
            replace("RecipeIngredientRole.CATALYST", "RecipeIngredientRole.CRAFTING_STATION")
            replace("mezz.jei.api.recipe.RecipeType", "mezz.jei.api.recipe.types.IRecipeType")
            replace("mezz/jei/api/recipe/RecipeType", "mezz/jei/api/recipe/types/IRecipeType")
        }
    }
}

// ---------------------------------------------------------------------------------------------------
// One-command multi-loader publish. Runs each node's publishMods (CurseForge upload, see
// build.gradle.kts) for every Stonecutter version, regardless of the currently active one.
//   ./gradlew publishAllVersions
// ---------------------------------------------------------------------------------------------------
// Use just the current release section unless CI supplies its own notes.
val releaseVersion = providers.gradleProperty("mod.version").get()
val releaseChangelog by extra(
    providers.environmentVariable("CHANGELOG").orElse(
        providers.fileContents(layout.projectDirectory.file("CHANGELOG.md")).asText.map { text ->
            val header = "## $releaseVersion"
            text.lineSequence()
                .dropWhile { it.trim() != header }.drop(1)
                .takeWhile { !it.startsWith("## ") }
                .joinToString("\n").trim()
        }
    )
)

tasks.register("architectureCheck") {
    group = "verification"
    description = "Checks FI source layout, dependencies and client bindings for each Stonecutter node."
    dependsOn(stonecutter.tasks.named("runTooltipArchitectureTest").map { it.values })
}

tasks.register("verifyAllVersions") {
    group = "verification"
    description = "Builds and checks every loader before the first upload."
    dependsOn(stonecutter.tasks.named("build").map { it.values })
    inputs.property("releaseNotes", releaseChangelog)
    doLast {
        require(releaseChangelog.get().isNotBlank()) { "Missing changelog for $releaseVersion" }
    }
}

subprojects {
    // The upload itself must wait for every check, even when Gradle runs tasks in parallel.
    tasks.matching { it.name == "publishCurseforge" }.configureEach {
        dependsOn(":verifyAllVersions")
    }
}

tasks.register("publishAllVersions") {
    group = "publishing"
    description = "Builds and publishes every Minecraft/loader version to CurseForge."
    dependsOn(stonecutter.tasks.named("publishMods").map { it.values })
}

// Upload each loader file serially to avoid CurseForge API rate limiting.
stonecutter.tasks.order("publishCurseforge")

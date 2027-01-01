import net.fabricmc.loom.util.ModPlatform

plugins {
    id("dev.architectury.loom") version "1.11-SNAPSHOT"
    id("me.modmuss50.mod-publish-plugin") version "2.1.1"
}

val loader = loom.platform.get()
val mcVersion = property("vers.mcVersion").toString()
val javaVersion = if (stonecutter.eval(mcVersion, ">=1.20.6")) 21 else 17
val modId = property("mod.id").toString()
val modName = property("mod.name").toString()
val modVersion = property("mod.version").toString()
val modDescription = property("mod.description").toString()
val modAuthors = property("mod.authors").toString()
val forgeLoaderRange = (findProperty("vers.forge.loaderRange") ?: "").toString()
val forgeVersionRange = (findProperty("vers.forge.versionRange") ?: "").toString()
val neoforgeLoaderRange = (findProperty("vers.neoforge.loaderRange") ?: "").toString()
val neoforgeVersionRange = (findProperty("vers.neoforge.versionRange") ?: "").toString()
val jeiVersion = property("deps.jei").toString()
val jeiMinimumVersion = (findProperty("deps.jei.minimum") ?: jeiVersion).toString()
// Runtime-only override so a build compiled against deps.jei can be smoke-tested against another
// JEI release: ./gradlew runClient -Pjei.runtime.1.20.1=15.48.0.179
// Force Maven's default jar for overrides because JEI 15.49-15.56 also publish an unshaded
// java-runtime variant that is incomplete when loaded as a standalone mod.
val jeiRuntimeOverride = findProperty("jei.runtime.$mcVersion")?.toString()
val jeiRuntimeVersion = jeiRuntimeOverride
    ?.let { if ('@' in it) it else "$it@jar" }
    ?: jeiVersion
val neoforgeRuntimeVersion = (findProperty("neoforge.runtime.$mcVersion")
    ?: property("vers.deps.fml")).toString()
val mezzConfigRuntimeVersion = findProperty("mezzConfig.runtime.$mcVersion")?.toString()
val mekanismVersion = (findProperty("deps.mekanism") ?: "").toString()
val cofhCoreVersion = (findProperty("deps.cofhCore") ?: "").toString()
val thermalCoreVersion = (findProperty("deps.thermalCore") ?: "").toString()
val thermalFoundationVersion = (findProperty("deps.thermalFoundation") ?: "").toString()
val farmersDelightVersion = (findProperty("deps.farmersDelight") ?: "").toString()
val mixinExtrasCommonVersion = (findProperty("deps.mixinExtrasCommon") ?: "0.3.6").toString()
val mixinExtrasForgeVersion = (findProperty("deps.mixinExtrasForge") ?: "").toString()
val compatTestRuntimeModJars = (findProperty("compatTest.runtimeModJars.$mcVersion") ?: "")
    .toString()
    .split(',')
    .map(String::trim)
    .filter(String::isNotEmpty)

group = property("mod.group").toString()
version = "$modVersion+$mcVersion"
base.archivesName = modId

loom {
    silentMojangMappingsLicense()
    if (loader == ModPlatform.FORGE) {
        mixin {
            useLegacyMixinAp = true
            defaultRefmapName = "$modId.refmap.json"
        }
        forge {
            mixinConfig("$modId.mixins.json")
        }
    }
    if (stonecutter.current.isActive) {
        runConfigs.all {
            ideConfigGenerated(true)
            runDir("../../run")
        }
    }
    findProperty("compatTest.runDirectory.$mcVersion")?.toString()?.let { directory ->
        val target = rootProject.file(directory).canonicalFile
        require(target.toPath().startsWith(rootProject.projectDir.canonicalFile.toPath())) {
            "Compatibility test run directory must stay inside the workspace"
        }
        runConfigs.all { runDir(target.relativeTo(projectDir).invariantSeparatorsPath) }
    }
    if (project.findProperty("compatTest.benchmark") == "true") {
        runConfigs.all {
            vmArg("-Djet.benchmark=true")
            vmArg("-Djet.benchmark.autoExit=true")
            if (project.findProperty("compatTest.reloadDuringIndex") == "true") {
                vmArg("-Djet.benchmark.reloadDuringIndex=true")
            }
            project.findProperty("compatTest.tooltipPrefix")?.toString()?.let {
                vmArg("-Djet.benchmark.tooltipPrefix=$it")
            }
        }
    }
}

repositories {
    mavenCentral()
    maven("https://maven.minecraftforge.net/")
    maven("https://maven.neoforged.net/releases")
    maven("https://maven.blamejared.com")
    maven("https://maven.covers1624.net/")
    maven("https://api.modrinth.com/maven")
}

dependencies {
    minecraft("com.mojang:minecraft:$mcVersion")
    mappings(loom.officialMojangMappings())
    compileOnly("io.github.llamalad7:mixinextras-common:$mixinExtrasCommonVersion")
    compatTestRuntimeModJars.forEach { modRuntimeOnly(files(rootProject.file(it))) }

    if (loader == ModPlatform.FORGE) {
        "forge"("net.minecraftforge:forge:$mcVersion-${property("vers.deps.fml")}")

        modCompileOnly("mezz.jei:jei-$mcVersion-forge-api:$jeiVersion")
        compileOnly("mezz.jei:jei-$mcVersion-core:$jeiVersion")
        compileOnly("mezz.jei:jei-$mcVersion-common:$jeiVersion")
        compileOnly("mezz.jei:jei-$mcVersion-lib:$jeiVersion")
        compileOnly("mezz.jei:jei-$mcVersion-gui:$jeiVersion")
        modRuntimeOnly("mezz.jei:jei-$mcVersion-forge:$jeiRuntimeVersion")

        modRuntimeOnly("maven.modrinth:mekanism:$mekanismVersion")
        modRuntimeOnly("maven.modrinth:cofh-core:$cofhCoreVersion")
        modRuntimeOnly("com.teamcofh:thermal_core:$thermalCoreVersion")
        modRuntimeOnly("maven.modrinth:thermal-foundation:$thermalFoundationVersion")
        modRuntimeOnly("maven.modrinth:farmers-delight:$farmersDelightVersion")
        "forgeRuntimeLibrary"("io.github.llamalad7:mixinextras-common:$mixinExtrasCommonVersion")
        modRuntimeOnly("io.github.llamalad7:mixinextras-forge:$mixinExtrasForgeVersion")
    } else {
        "neoForge"("net.neoforged:neoforge:$neoforgeRuntimeVersion")

        // JEI 19.x (1.21.1) NeoForge artifact coordinates. Sub-artifact split may need
        // adjustment once the JEI internals are ported (see docs plan, phase 3).
        modCompileOnly("mezz.jei:jei-$mcVersion-neoforge-api:$jeiVersion")
        modCompileOnly("mezz.jei:jei-$mcVersion-common-api:$jeiVersion")
        compileOnly("mezz.jei:jei-$mcVersion-common:$jeiVersion")
        compileOnly("mezz.jei:jei-$mcVersion-lib:$jeiVersion")
        compileOnly("mezz.jei:jei-$mcVersion-gui:$jeiVersion")
        modRuntimeOnly("mezz.jei:jei-$mcVersion-neoforge:$jeiRuntimeVersion")
        if (mezzConfigRuntimeVersion != null) {
            modRuntimeOnly("net.mezzdev.config:mezz_config-$mcVersion-neoforge:$mezzConfigRuntimeVersion")
        }
    }
}

tasks {
    matching { it.name == "createMinecraftArtifacts" }.configureEach {
        dependsOn("stonecutterGenerate")
    }

    processResources {
        val props = mapOf(
            "id" to modId,
            "name" to modName,
            "version" to modVersion,
            "description" to modDescription,
            "authors" to modAuthors,
            "minecraftVersion" to mcVersion,
            "minecraftVersionRange" to "[$mcVersion,1.21.2)",
            "forgeLoaderRange" to forgeLoaderRange,
            "forgeVersionRange" to forgeVersionRange,
            "neoforgeLoaderRange" to neoforgeLoaderRange,
            "neoforgeVersionRange" to neoforgeVersionRange,
            "jeiMinimumVersion" to jeiMinimumVersion,
            "mixinCompat" to "JAVA_$javaVersion",
        )
        inputs.properties(props)
        inputs.property("legacyMixinRefmap", loader == ModPlatform.FORGE)
        if (loader == ModPlatform.NEOFORGE) {
            // Loom remaps NeoForge hooks directly. Only the Forge node generates a legacy refmap.
            filesMatching("$modId.mixins.json") {
                filter { line -> if (line.trim().startsWith("\"refmap\"")) "" else line }
            }
        }
        filesMatching(listOf("META-INF/mods.toml", "META-INF/neoforge.mods.toml", "pack.mcmeta", "$modId.mixins.json")) {
            expand(props)
        }
    }

    withType<JavaCompile> {
        options.encoding = "UTF-8"
        options.release = javaVersion
    }

}

java {
    withSourcesJar()
    toolchain.languageVersion = JavaLanguageVersion.of(javaVersion)
}

val tooltipJavaVersion = javaVersion
sourceSets.test { java.exclude("**/Tooltip*Test.java") }
val tooltipTestSources = fileTree(rootProject.file("src/test/java")) {
    include("**/Tooltip*Test.java")
}
val compileTooltipTests = tasks.register<JavaCompile>("compileTooltipTests") {
    dependsOn(tasks.named("classes"))
    source(tooltipTestSources)
    classpath = sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    destinationDirectory.set(layout.buildDirectory.dir("classes/tooltipTest"))
    javaCompiler.set(javaToolchains.compilerFor {
        languageVersion.set(JavaLanguageVersion.of(javaVersion))
    })
}
val tooltipTests = listOf(
    "TooltipArchitectureTest",
    "core.diagnostics.TooltipMemoryDiagnosticsTest",
    "platform.runtime.client.TooltipPluginThreadPolicyTest",
    "content.ingredients.TooltipContentFilterTest",
    "compat.minecolonies.TooltipMineColoniesAttributesTest",
    "platform.index.client.TooltipDeferredStorageTest",
    "platform.index.client.TooltipDirectSearchStorageTest",
    "platform.publication.client.TooltipUiRefreshBatchTest",
    "core.index.TooltipPipelineTest",
    "core.publication.client.TooltipBuildGateTest",
    "core.runtime.client.TooltipStartupThreadGuardTest",
    "core.recipe.TooltipRecipeLifecycleTest",
    "platform.index.client.TooltipBackendTest",
    "platform.recipe.TooltipUidCompatibilityTest",
    "core.runtime.TooltipCaptureContextTest",
    "core.index.TooltipSearchIndexTest",
    "core.index.TooltipSortKeysTest",
    "platform.jei.selection.TooltipAbiTest",
    "platform.jei.selection.TooltipGuiRenderGuardTest"
).map { testClass ->
    tasks.register<JavaExec>("run" + testClass.substringAfterLast('.')) {
        dependsOn(compileTooltipTests)
        classpath = files(compileTooltipTests.flatMap { it.destinationDirectory }) +
            sourceSets.main.get().output + sourceSets.main.get().compileClasspath
        mainClass.set("com.tonywww.jeioptimize.$testClass")
        if (testClass == "TooltipArchitectureTest") {
            classpath(rootProject.file("src/test/resources"))
            systemProperty("jet.architecture.root", rootProject.projectDir.absolutePath)
        } else if (testClass == "platform.jei.selection.TooltipAbiTest") {
            dependsOn("runTooltipArchitectureTest")
            classpath(rootProject.file("src/test/resources"))
            if (loader == ModPlatform.NEOFORGE) {
                // Loom can qualify bare Mixin selectors against the compile-time JEI during remap.
                val remapped = tasks.named<net.fabricmc.loom.task.RemapJarTask>("remapJar").flatMap { it.archiveFile }
                inputs.file(remapped)
                doFirst { systemProperty("jet.abi.remappedJar", remapped.get().asFile.absolutePath) }
            }
        }
        if (testClass == "compat.minecolonies.TooltipMineColoniesAttributesTest" && loader == ModPlatform.FORGE) {
            args("--native-attributes")
        }
        javaLauncher.set(javaToolchains.launcherFor {
            languageVersion.set(JavaLanguageVersion.of(tooltipJavaVersion))
        })
        val jars = findProperty("tooltipTest.jars.$mcVersion") ?: findProperty("tooltipTest.jars")
        jars?.toString()?.let { args(it.split(';').filter(String::isNotBlank)) }
    }
}
tasks.register("tooltipTest") {
    group = "verification"
    description = "Runs tooltip capture, reference substring index and ABI tests without launching Minecraft."
    dependsOn(tooltipTests)
}
tasks.named("check") { dependsOn("tooltipTest") }

// ---------------------------------------------------------------------------------------------------
// CurseForge publishing via me.modmuss50.mod-publish-plugin.
//
// Uploads this loader node's remapped jar; the root stonecutter.gradle.kts `publishAllVersions` task
// publishes every loader in one go. Secrets/ids are read lazily (only when a publish task runs), so
// ordinary builds are unaffected:
//   - CURSEFORGE_TOKEN     env var (preferred for CI), or curseforge.token in your USER-level
//     ~/.gradle/gradle.properties (never commit it).
//   - curseforge.projectId numeric id from the CurseForge project page (non-secret, in gradle.properties).
//
// Usage:
//   ./gradlew publishAllVersions                         # both loaders
//   ./gradlew :1.20.1-forge:publishMods                  # a single loader
//   ./gradlew publishAllVersions -Ppublish.dryRun=true   # validate the whole flow, upload nothing
// ---------------------------------------------------------------------------------------------------
val releaseChangelog: Provider<String> by rootProject.extra
publishMods {
    // Architectury Loom's final (remapped) artifact - not the raw jar task output.
    file = tasks.named<net.fabricmc.loom.task.RemapJarTask>("remapJar").flatMap { it.archiveFile }
    version = project.version.toString() // e.g. 0.2.0+1.20.1 - unique per loader via mcVersion
    displayName = "${property("mod.name")} ${property("mod.version")} - MC $mcVersion (${loader.id()})"
    modLoaders.add(loader.id())
    type = STABLE

    // Validate the pipeline without uploading: -Ppublish.dryRun=true
    dryRun = providers.gradleProperty("publish.dryRun").map { it.toBoolean() }.orElse(false)

    changelog = releaseChangelog

    curseforge {
        projectId = providers.gradleProperty("curseforge.projectId")
        accessToken = providers.environmentVariable("CURSEFORGE_TOKEN")
            .orElse(providers.gradleProperty("curseforge.token"))
        minecraftVersions.add(mcVersion)
        javaVersions.add(JavaVersion.toVersion(javaVersion))
        // Client-side JEI startup optimizer. CurseForge (plugin 2.x) needs at least one environment.
        client = true
        server = false
    }
}

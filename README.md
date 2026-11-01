# Just Enough Threads

A Minecraft mod for **Forge (1.20.1)** and **NeoForge (1.21.1 and 26.1.2)** that speeds up [JEI (Just Enough Items)](https://www.curseforge.com/minecraft/mc-mods/jei) startup by moving its heaviest work off the main thread and across CPU cores.

In large modpacks, JEI spends several seconds building its ingredient search index and processing recipes while the game sits on the loading screen. Just Enough Threads removes the biggest of those costs from the loading screen and replaces expensive generated anvil and grindstone combinations with compact representative sets, so you get into your world sooner without losing recipe coverage.

## What it does

- **Responsive, serial JEI startup** — `asyncStartup` (on by default)

  JEI startup runs on one dedicated background thread, so the render thread can keep updating while
  recipes and the runtime are built. Plugin callbacks keep JEI's original order and are never run
  concurrently. Plugins known to call main-thread-only APIs are routed to the client thread through
  the configurable `mainThreadPlugins` list. Final `onRuntimeAvailable` callbacks also return there
  before runtime publication. Leaving the world, timing out, or losing the server cancels the active
  generation, interrupts its build, and prevents stale publication.

- **Client-tick-budgeted ingredient filter build** — `asyncIngredientFilter` (on by default)

  JEI's "Building ingredient filter" step (its search index over every item and fluid) normally runs on the main thread and blocks loading for several seconds in large packs. This mod builds an isolated index in real chunks on worker threads after world entry. The inventory shows completed chunks in a progress bar; at 100%, the client atomically swaps the finished index and refreshes the sidebar once. If the worker build fails, it falls back to JEI's synchronous build.

  Visible effect: the game remains responsive while the bar advances, and the JEI item list appears complete in one update instead of repeatedly rebuilding partial pages.

  On JEI builds with Lucene search (15.73+, 19.68+, 29.51+), ingredients are added to JEI's own search on client ticks, then each search storage writes its index on a separate tick before the sidebar appears. Builds that create the whole search in one factory call (15.24-15.72, 19.42-19.67, 29.43-29.50) receive an empty search that is filled the same way, with JEI's bulk builders kept open until the last ingredient; JEI 19.37-19.39 collect the constructor's individual adds instead.

  While this progress panel is visible, JEI-specific keyboard and mouse actions are temporarily
  ignored because JEI has registered those listeners but has not published the runtime they need.
  Normal inventory input remains available, and JEI controls activate automatically at completion.

- **Experimental recipe ingredient pre-resolution** — `parallelVanillaRecipes` (off by default)

  This option resolves recipe ingredient tags across worker threads before JEI reads them. It can help some packs, but custom recipes and lazy ingredient caches are not guaranteed to be thread-safe, so it is opt-in and should be benchmarked against the specific pack.

- **Coverage-preserving generated recipe compaction** — on by default

  JEI's synthetic anvil and grindstone examples are limited before expensive item-stack and menu
  simulation. Every applicable enchantment remains visible on up to three distinct item families,
  with up to 16 generic repair examples. When Iron's Spells 'n Spellbooks is installed, its Arcane
  Anvil imbuing matrix is reduced to a minimal representative set that still covers every eligible
  item and every spell level. The integration is optional and safely falls back if its API changes.

Every optimization sits behind a config flag and degrades safely to JEI's stock behavior. If anything looks wrong, set `enabled = false` to turn the whole mod off.

## Results

Measured in a large modpack (roughly 21,000 items and fluids and 34,000 vanilla-type recipes), entering the same world on the same machine with the optimizations off vs on:

| JEI startup timer | Optimizations off | Optimizations on |
|-------------------|-------------------|------------------|
| Building runtime | 5.18 s | 0.55 s |
| Starting JEI (total) | 10.7 s | 6.4 s |

The ingredient search index (the biggest single cost) moves off the main thread: JEI's on-thread "Building ingredient filter" step drops from several seconds to about 0.1 s, and the real index build (about 8 s here) runs on worker threads after you are already in the world.

Results vary with hardware and pack size. Measure your own with `scripts/measure-optimizations.ps1` (see [docs/optimization-measurement.md](docs/optimization-measurement.md)).

## Requirements

| Minecraft | Loader | JEI |
|-----------|--------|-----|
| 1.20.1 | Forge 47.4.4+ | 15.20.0.120 |
| 1.21.1 | NeoForge 21.1.x | 19.27.0.340 |
| 26.1.2 | NeoForge 26.1.2.109+ | 29.43.0.100+ |

Client-side only. JEI is a required dependency. The Minecraft 26.1.2 build accepts JEI 29.43.0.100 and newer, and is compiled and tested with JEI 29.43.0.107. It also requires Java 25 and JEI's MezzConfig dependency (0.6.3 for JEI 29.43.0.107).

Because the mod hooks JEI's internal classes, a very different JEI build may move the internals it patches. Use the listed versions or rebuild the mod against your JEI if its internals change.

## Configuration

Config file: `config/justenoughthreads-client.toml`

When upgrading from an older release, `config/jei_optimize-client.toml` is copied automatically if
the new file does not exist. The legacy file is left untouched and never overwrites a new config.
JEI's built-in creative-tab enumeration and GUI runtime construction stay on the client thread
automatically and do not need entries in `mainThreadPlugins`. The same applies to known recipe
callbacks that modify runtime ingredients or, on Minecraft 26.1.2, lay out ritual text using fonts.

| Option | Section | Default | Description |
|--------|---------|---------|-------------|
| `enabled` | general | `true` | Master switch. When `false`, the mod does nothing and JEI behaves normally. |
| `asyncStartup` | async | `true` | Run JEI startup serially on a dedicated background thread; cancel it on world exit, timeout, or server shutdown. |
| `mainThreadPlugins` | async | Five known plugin IDs | Route matching JEI plugin callbacks to the client thread. Add a full `modid:path`, or just `modid` to match every plugin from that mod. |
| `asyncIngredientFilter` | async | `true` | Build an isolated ingredient filter in client-thread-safe chunks, then publish the complete sidebar once. |
| `parallelVanillaRecipes` | async | `false` | Experimentally pre-resolve recipe ingredients across worker threads. |
| `workerThreads` | async | `0` | Worker count for derived tasks; `0` selects CPU cores minus two, clamped to 1-8. |
| `parallelThreshold` | async | `250` | Minimum immutable snapshot count before pure index work uses multiple workers. |
| `pluginTiming` | diagnostics | `false` | Log per-plugin, per-phase JEI startup timings (for measurement). |
| `memoryDiagnostics` | diagnostics | `false` | Sample whole-JVM heap use every 250 ms during JEI startup; log the observed peak and GC count/time changes. No explicit GC is requested; these values are not JEI-owned or retained heap sizes. |
| `registrationCounts` | diagnostics | `false` | Log per-plugin recipe and ingredient registration counts. |
| `stallWatchdog` | diagnostics | `true` | Sample and report code responsible for a JEI phase that exceeds the configured threshold. |
| `disableAnvilRepairRecipes` | jeiContent | `false` | Hide all generated anvil repair recipes. Overrides representative optimization for this recipe class. |
| `disableAnvilEnchantRecipes` | jeiContent | `false` | Hide all generated anvil enchanting recipes. Overrides representative optimization for this recipe class. |
| `optimizeAnvilRepresentatives` | jeiContent | `true` | Keep coverage-preserving anvil examples instead of every generated item combination. |
| `anvilRepresentativesPerEnchantment` | jeiContent | `3` | Maximum distinct item families retained for each anvil enchantment. |
| `anvilRepairRepresentatives` | jeiContent | `16` | Maximum generic material-repair examples retained for the anvil. |
| `optimizeGrindstoneRepresentatives` | jeiContent | `true` | Keep coverage-preserving examples on JEI versions that generate synthetic grindstone recipes. |
| `grindstoneRepresentativesPerEnchantment` | jeiContent | `3` | Maximum distinct item families retained for each removable enchantment. |
| `grindstoneRepairRepresentatives` | jeiContent | `16` | Maximum generic self-repair examples retained for the grindstone. |
| `compactIronsSpellsImbuing` | jeiContent | `true` | Compact optional Iron's Spells Arcane Anvil imbuing combinations while preserving every item and spell level. |
| `indexedBrewingLookup` | jeiContent | `true` | Replace repeated brewing recipe scans with a generation-scoped hash index that falls back if it diverges. |
| `skipRedundantMenuUpdates` | jeiContent | `true` | On supported JEI builds, calculate hidden anvil/grindstone results once after both inputs are installed. |
| `lazyRecipeLayouts` | syncOptimizations | `true` | On legacy eager-layout JEI builds, create large categories one visible page at a time. |
| `lazyRecipeLayoutThreshold` | syncOptimizations | `200` | Recipe count above which legacy lazy layouts activate; affected categories skip bookmark/craftable-first sorting. |
| `aggressiveCelestialForgeReinforce` | jeiContent | `false` | Limit Celestial Forge reinforce previews to representative item families. This can remove direct focus hits. |
| `aggressiveEmbersDawnstoneAnvil` | jeiContent | `false` | Limit compacted Embers anvil groups to representative tools. This can remove direct focus hits. |
| `aggressiveSfmFallingAnvil` | jeiContent | `false` | Limit SFM's unfiltered disenchantment overview per enchantment; focused queries retain the original path. |
| `aggressiveRepresentativesPerGroup` | jeiContent | `3` | Item-family limit for explicitly enabled aggressive integration modes. |
| `aggressiveGenericRepairRepresentatives` | jeiContent | `16` | Example limit for generic repair recipes in explicitly enabled aggressive modes. |
| `prefilterTinkersIngredients` | jeiContent | `false` | Remove `#tconstruct:modifiable` and `#tconstruct:parts` stacks before JEI builds its global item index. |
| `tinkersIngredientFilterAdditionalTags` | jeiContent | `""` | Comma-separated item tags added to the Tinkers prefilter; a leading `#` is optional. |

Remaining flags in the file are experimental and off by default.

## Measuring the effect

`scripts/measure-optimizations.ps1` helps you run a before/after comparison of JEI startup timings in your own instance. See [docs/optimization-measurement.md](docs/optimization-measurement.md) for the full procedure.

For loading memory, allocation stacks and retained-object analysis, see the [three-version memory study](docs/memory-study-2026-10-13.md) and `scripts/test-jei-memory.ps1`.

## Building

Run Gradle on JDK 21 or newer. The Forge (1.20.1) target compiles to Java 17, NeoForge (1.21.1) to Java 21, and NeoForge (26.1.2) to Java 25. A JDK 25 toolchain must be available to build the 26.1.2 target.

    ./gradlew build

`build` compiles and jars **all three targets**. The jars land in each version's build folder:

    versions/1.20.1-forge/build/libs/justenoughthreads-<version>+1.20.1.jar
    versions/1.21.1-neoforge/build/libs/justenoughthreads-<version>+1.21.1.jar
    versions/26.1.2-neoforge/build/libs/justenoughthreads-<version>+26.1.2.jar

Build or launch the new target separately:

    ./gradlew :26.1.2-neoforge:build
    ./gradlew :26.1.2-neoforge:runClient

Minecraft 26.1.2 uses ModDevGradle and unobfuscated names; its ordinary JAR is the release artifact. The older targets continue to use Loom and remapped JARs. JEI 29 uses separate constructor checks for native indexing, the GUI extraction API, object UIDs, and the new recipe registration signatures. Category UI registration runs on the client thread because font measurement can upload glyphs in this Minecraft version.

For an existing test world in the target's run directory:

    ./scripts/test-jei-compat.ps1 -Loader neoforge -MinecraftVersion 26.1.2 -World port-test -RequireSidebar

### Publishing

`scripts/dryrun.ps1` and `scripts/publish.ps1` build every loader and push the release to CurseForge via the `mod-publish-plugin`:

    ./scripts/dryrun.ps1     # build all targets, validate the pipeline, upload NOTHING
    ./scripts/publish.ps1    # build all targets, then publish to CurseForge (asks to confirm)

The upload token is read from the `CURSEFORGE_TOKEN` environment variable, or `curseforge.token` in your user-level `~/.gradle/gradle.properties` (never commit it). The numeric `curseforge.projectId` lives in `gradle.properties`.

## How it works

The mod is Mixin-based and hooks JEI's own internal classes (`@Pseudo` mixins with `remap = false`), so it is tied to a specific JEI version. Every hook checks its config flag (and the master `enabled`) first; when a flag is off the hook is inert and JEI runs unchanged.

### Budgeted ingredient filter build (`asyncIngredientFilter`)

`IngredientFilterMixin` targets JEI's `IngredientFilter` (the ten-argument constructor; `IngredientFilterIncrementalMixin`, `IngredientFilterFactoryMixin` and `IngredientFilterDirectSearchMixin` cover the later constructor shapes, and `JeiOptMixinPlugin` applies exactly one of them):

1. **Skip the constructor's eager indexing loop.** A `@Redirect` suppresses JEI's normal per-ingredient insertion while the dedicated startup path is active.
2. **Populate one isolated index in safe steps.** `AsyncIngredientFilterBuilder.buildBudgetedAsync(...)` runs visibility and search insertion work from the client tick queue, checking the deadline after every ingredient. Third-party tooltip, tag, creative-tab, and color helpers never run on the startup or worker threads.
3. **Publish only the complete filter.** The JEI startup thread waits while the render thread keeps ticking. Once the isolated index is complete, the constructor installs it and JEI later publishes the whole runtime on the client thread.

Because the index is unreachable from a published runtime until completion, JEI never serves a
partially built sidebar. Project-owned duplicate search, sort, and recipe preheat indexes have been
retired; their old config keys are accepted but ignored.

JEI installs its container input listeners before `Internal.setRuntime(...)`. `JeiClientInputGuardMixin`
returns "not handled" from those listeners while startup progress is active, preventing early R/U,
click, scroll, or drag handling from reading a missing runtime without blocking vanilla screen input.
JEED 1.20 also exposes effect clicks before its JEI helpers and runtime are ready, so an optional
ABI-checked guard ignores only that effect activation until the current runtime is published. It
does not intercept Minecraft's global mouse handler, and ordinary inventory slots remain usable
while JEI loads. Other screen extensions need similarly narrow compatibility guards if they access
unpublished JEI state.

### Experimental recipe ingredient pre-resolution (`parallelVanillaRecipes`)

`VanillaRecipesMixin` targets JEI's `VanillaRecipes`:

- At the head of `getCraftingRecipes`, `VanillaRecipeWarmup` snapshots the recipe manager and asks worker threads to resolve each recipe's ingredient tags before JEI performs its normal validation.
- JEI still validates, orders and registers every recipe on the main thread; the worker results are discarded after populating Minecraft's lazy ingredient caches.
- Modded `Recipe` implementations and ingredient caches may perform mutable or main-thread-only work. The feature therefore defaults off and should only be enabled after testing the target modpack.

### Generated recipe compaction

The anvil and grindstone hooks filter candidates before JEI performs its expensive output or menu
simulation. Selection is stable and keeps distinct item families where possible, so each applicable
enchantment remains discoverable without generating the full item-by-enchantment matrix. Generic
repair examples use separate limits. Setting either legacy `disableAnvil*Recipes` option to `true`
still skips that entire generator and takes precedence over representative selection.

Iron's Spells support is loaded only when its JEI classes are present. Its item-by-spell-level matrix
is reduced from $W \times S$ combinations to $\max(W, S)$ representative recipes while covering all
$W$ eligible items and all $S$ spell levels. No hard dependency on Iron's Spells is added.

Supported JEI builds use a generation-scoped hash index for repeated brewing recipe lookups. The
index checks its collection identity and size on every lookup; any mismatch disables it for that
lifecycle and restores JEI's scan. Forge JEI 15.48 also suppresses redundant hidden anvil and
grindstone slot updates and calculates one final result after both inputs are installed.

JEI 15.20 categories above `lazyRecipeLayoutThreshold` create layouts only when their page is
viewed, using a bounded 512-layout cache. This avoids large GUI-opening stalls but skips that
category's bookmark-first and craftable-first sorting. Newer JEI keeps its upstream layout path.

### Shared infrastructure

- **Startup executor** (`JeiOptExecutors`) — a single-flight daemon executor for serial JEI startup. Each start has a generation token; stop cancels and interrupts it. Runtime callbacks and publication are generation-checked on the client thread.
- **Worker pools** (`JeiOptExecutors`) — low-priority daemon workers inherit the mod class loader. A bounded fixed pool coordinates lifecycle work; a dedicated ForkJoin pool handles only immutable snapshot computation. `workerThreads=0` chooses an automatically bounded size.
- **Client-tick work queue** (`JeiOptClientTickQueue` + `ClientTickHookMixin`) — a queue drained a little each client tick under a time budget, used to run main-thread finalize work (such as the index swap) a piece at a time instead of blocking a single frame.
- **Mixin registration** — all hooks are listed in `justenoughthreads.mixins.json`. On Forge they are registered through Architectury Loom's `forge.mixinConfig`; on NeoForge through the `[[mixins]]` entry in `neoforge.mods.toml`. Either way this is what actually loads them in both the development and production environments.

### Diagnostics

`pluginTiming` and `registrationCounts` add per-plugin, per-phase JEI startup timing and registration-count logging. They are off by default and cost nothing when off; the measurement script turns them on to read the numbers.

## License

All Rights Reserved.

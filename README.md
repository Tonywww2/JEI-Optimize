# Just Enough Threads

A Minecraft mod for **Forge (1.20.1)** and **NeoForge (1.21.1 and 26.1.2)** that speeds up [JEI (Just Enough Items)](https://www.curseforge.com/minecraft/mc-mods/jei) startup by moving its heaviest work off the main thread and across CPU cores.

In large modpacks, JEI spends several seconds building its ingredient search index and processing recipes while the game sits on the loading screen. Just Enough Threads removes the biggest of those costs from the loading screen and replaces expensive generated anvil and grindstone combinations with compact representative sets, so you get into your world sooner without losing recipe coverage.

## What it does

- **Background JEI startup** — `asyncStartup` (on by default)

  A dedicated startup thread runs plugins serially by default. The client thread handles plugins
  listed in `mainThreadPlugins` and all `onRuntimeAvailable` callbacks. JET can spread those
  callbacks across ticks in JEI order and refresh each affected grid once after installation.
  A single slow callback can still exceed the budget. Leaving the world cancels pending work.

- **Budgeted ingredient indexing** — `asyncIngredientFilter` (on by default)

  JET builds the search index on client ticks. When the game uses an FPS limit, eligible indexing
  tasks can also use time left before the limiter. The progress bar reserves its last 10% for
  runtime callbacks and installation. The sidebar stays hidden until the complete runtime is ready.

  On supported Lucene builds (15.73+, 19.68+, 29.51+), JET refreshes verified JEI indexes on the client thread. Large pending queues can be refreshed in stages. Other search providers keep their native behavior. On factory builds (15.24–15.72, 19.42–19.67, 29.43–29.50), small bulk builders can finish in the remaining tick budget. JEI 19.37–19.39 use individual insertions. If a deferred write fails, JET retries once with a fresh native search on the client thread. Leaving the world cancels the build.

  During a resource reload or language change, JET refreshes the full index before publishing the sidebar. Early builds with incompatible search insertion methods, including JEI 15.20.0.111, use JEI's native filter.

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

An early measurement from version 0.2.0 (July 2026), in a large modpack (roughly 21,000 items and fluids and 34,000 vanilla-type recipes), entering the same world on the same machine with the optimizations off vs on:

| JEI startup timer | Optimizations off | Optimizations on |
|-------------------|-------------------|------------------|
| Building runtime | 5.18 s | 0.55 s |
| Starting JEI (total) | 10.7 s | 6.4 s |

That version built the search index on worker threads. JEI startup has since moved to one dedicated background thread and the index is now filled on client ticks, so the table describes the early design rather than the current one.

In All the Mods 9 (about 90,000 ingredients), the 0.14.0 startup fixes cut JEI's own startup timer from 305 s to 218 s and its longest frame from 166 s to 7.5 s compared with 0.13.8; see [docs/tasks/atm9-startup-remediation.md](docs/tasks/atm9-startup-remediation.md).

The [pre-release comparison for 0.15.1](docs/shared-index-scheduling-0.15.0.md) covers Forge 1.20.1, SDBF, ATM9 and ATM11. It reports recipe references, time to a visible sidebar, process CPU time and search checks separately. The unmodified SDBF pack uses a separate runtime-ready measurement because its first-join screen can obscure the sidebar.

Results vary with hardware and pack size. Measure your own with `scripts/measure-optimizations.ps1` (see [docs/optimization-measurement.md](docs/optimization-measurement.md)).

## Requirements

| Minecraft | Loader | JEI (built against) | Released JEI checked |
|-----------|--------|---------------------|----------------------|
| 1.20.1 | Forge 47.4.4+ | 15.20.0.120 | 15.20 - 15.74 |
| 1.21.1 | NeoForge 21.1.x | 19.27.0.340 | 19.27 - 19.70 |
| 26.1.2 | NeoForge 26.1.2.109+ | 29.43.0.100+ | 29.43 - 29.53 |

Client-side only. JEI is a required dependency. The Minecraft 26.1.2 build accepts JEI 29.43.0.100 and newer, and is compiled and tested with JEI 29.43.0.107. It also requires Java 25 and JEI's MezzConfig dependency (0.6.3 for JEI 29.43.0.107).

Because the mod hooks JEI's internal classes, each hook first checks that the installed JEI still has the exact internals it needs; when one has changed, that optimization switches itself off and JEI keeps its normal behavior. For 0.14.7, one released JEI build per minor version in the ranges above was checked against these gates.

## Configuration

Config file: `config/justenoughthreads-client.toml`

When upgrading from an older release, `config/jei_optimize-client.toml` is copied automatically if
the new file does not exist. The legacy file is left untouched and never overwrites a new config.
JEI's built-in creative-tab enumeration and GUI runtime construction stay on the client thread
automatically and do not need entries in `mainThreadPlugins`. The same applies to known recipe
callbacks that modify runtime ingredients or, on Minecraft 26.1.2, lay out ritual text using fonts.
Category registration measures text, so it also moves to the client thread when another mod has
replaced the client font's text measurement; replacement layout engines may only work on the render thread.

| Option | Section | Default | Description |
|--------|---------|---------|-------------|
| `enabled` | general | `true` | Master switch. When `false`, the mod does nothing and JEI behaves normally. |
| `asyncStartup` | async | `true` | Run JEI startup serially on a dedicated background thread; cancel it on world exit, timeout, or server shutdown. |
| `mainThreadPlugins` | async | Five known plugin IDs | Route matching JEI plugin callbacks to the client thread. Add a full `modid:path`, or just `modid` to match every plugin from that mod. |
| `asyncIngredientFilter` | async | `true` | Build the filter on client ticks and publish the complete sidebar once. Set both this key and `deferredIngredientFilter` to false to turn it off. |
| `ingredientFilterBudgetMs` | async | `10` | Target time for a client tick of indexing, in milliseconds. One ingredient or storage write can exceed it. |
| `adaptiveScheduling` | async | `true` | Share the current tick among waiting tasks. Adjust the end-of-slice reserve and writer batches using recent costs and queue pressure. |
| `frameSlackScheduling` | async | `true` | Use spare time before the FPS limiter for indexing on frames without a tick drain. At 60 FPS, reserve 2.5 ms and use at most 8 ms when more than 2 ms remain after the reserve. These values scale down at higher FPS caps. Plugin callbacks stay on ticks. |
| `overlappedExtraction` | async | `true` | Prepare mod search terms and enabled registry keys during recipe registration. Dynamic tooltips and tags still use JEI's live state. |
| `backgroundSort` | async | `true` | Prepare the first empty search order from integer ranks. Check the filtered result and comparator before reuse. |
| `budgetedPublication` | async | `true` | Target 8 ms between groups of runtime callbacks. Forge KubeJS and subsequent callbacks stay with the final install. |
| `parallelRecipePlugins` | async | `[]` | Experimental exact plugin IDs. Only adjacent audited read-only plugins that exclusively contribute via `addRecipes` are eligible. Their writes are replayed in JEI order. Leave empty for unaudited packs. |
| `ingredientFilterChunkSize` | async | `500` | Ingredients per progress step. JET checks the deadline after each ingredient. |
| `parallelVanillaRecipes` | async | `false` | Pre-resolve recipe ingredients during the first asynchronous startup only. Experimental and disabled by default. |
| `workerThreads` | async | `0` | Worker count for derived tasks; `0` selects CPU cores minus two, clamped to 1-8. |
| `parallelThreshold` | async | `250` | Minimum recipe count for experimental parallel vanilla recipe warmup. |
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
| `compactRecipeIndex` | syncOptimizations | `true` | Pack eligible shared recipe lists into integer arrays during compaction. Runtime additions append to a separate tail. |
| `kubeJsHideIndex` | syncOptimizations | `true` | Index repeated single-item hide requests on supported Forge KubeJS builds. Disable if another mod broadens vanilla matching rules. Restart after changing this setting. |
| `sharedRecipeIndex` | syncOptimizations | `true` | Share matching recipe sequences across ingredient UIDs within one recipe type and role. Restart the client after changing this setting. |
| `lazyRecipeLayouts` | syncOptimizations | `true` | On legacy eager-layout JEI builds, create large categories one visible page at a time. |
| `lazyRecipeLayoutThreshold` | syncOptimizations | `200` | Recipe count above which legacy lazy layouts activate; affected categories skip bookmark/craftable-first sorting. |
| `aggressiveCelestialForgeReinforce` | jeiContent | `false` | Limit Celestial Forge reinforce previews to representative item families. This can remove direct focus hits. |
| `aggressiveEmbersDawnstoneAnvil` | jeiContent | `false` | Limit compacted Embers anvil groups to representative tools. This can remove direct focus hits. |
| `aggressiveSfmFallingAnvil` | jeiContent | `false` | Limit SFM's unfiltered disenchantment overview per enchantment; focused queries retain the original path. |
| `aggressiveRepresentativesPerGroup` | jeiContent | `3` | Item-family limit for explicitly enabled aggressive integration modes. |
| `aggressiveGenericRepairRepresentatives` | jeiContent | `16` | Example limit for generic repair recipes in explicitly enabled aggressive modes. |
| `prefilterTinkersIngredients` | jeiContent | `false` | Remove `#tconstruct:modifiable` and `#tconstruct:parts` stacks before JEI builds its global item index. |
| `tinkersIngredientFilterAdditionalTags` | jeiContent | `""` | Comma-separated item tags added to the Tinkers prefilter; a leading `#` is optional. |

On supported MineColonies builds, `syncOptimizations.cacheMineColoniesToolScan` also reuses negative tool checks for plain items with default Forge actions within a single job. Stateful items, custom actions, matching tools and the original mining-level sort still run through MineColonies.

Remaining flags in the file are experimental and off by default.

## Measuring the effect

`scripts/measure-optimizations.ps1` helps you run a before/after comparison of JEI startup timings in your own instance. See [docs/optimization-measurement.md](docs/optimization-measurement.md) for the full procedure.

For loading memory, allocation stacks and retained-object analysis, see the [three-version memory study](docs/memory-study-2026-10-13.md) and `scripts/test-jei-memory.ps1`.

The [P0–P2 performance report](docs/performance-p0-p2-0.15.0.md) covers the FI build, per-stage allocations, CPU, sidebar latency and search checks. The opt-in benchmark can record startup spans in JFR. Run `java scripts/StartupProfileSummary.java recording.jfr` to summarize one startup, including sampled CPU load and GC pauses. See the [Forge and ATM11 follow-up](docs/startup-regressions-0.15.0.md) for paired measurements and [future loading strategies](docs/jei-loading-directions.md) for design options.

The [0.15.0 implementation report](docs/implementation-0.14.11.md) includes paired sidebar timings, allocation measurements, resource reload tests and compatibility results.

## Building

See [FI architecture and package ownership](ARCHITECTURE.md) for the shared source layout, platform adapters and client boundaries. Run `./gradlew architectureCheck` to check all three targets without launching Minecraft. The normal build runs these checks too.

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

The compatibility script uses a JDK 21 or newer from `JAVA_HOME` or looks under `Program Files\Java`, preferring JDK 21. Use `-JavaHome` to select another installation.

When overriding JEI, select a compatible Mezz Config version with `-MezzConfigVersion` as needed. For example, JEI 29.53.0.115 on Minecraft 26.1.2 requires Mezz Config 0.6.10 or a newer 0.x release. The script reports loader dependency errors and checks the actual JAR for exact numeric JEI versions.

Use `-RequireSidebar` on any target to require a visible sidebar and 120 search calls. Add `-ReloadDuringIndex` on a supported deferred filter to reload resources during indexing and verify the published elements and cache keys. Use an isolated test world. The script writes a 1 ms budget and 50-item steps for this test unless you pass `-KeepConfig`.

    ./scripts/test-jei-compat.ps1 -Loader forge -MinecraftVersion 1.20.1 -RunDirectory build/reload-test -World copied-world -ReloadDuringIndex

### Publishing

Run `./gradlew verifyAllVersions` to build and check all three targets and verify the current changelog. Each upload waits for all checks. The default release notes come from the section for `mod.version` in `CHANGELOG.md`. Set `CHANGELOG` to supply custom notes.

`scripts/dryrun.ps1` and `scripts/publish.ps1` build every loader and push the release to CurseForge via the `mod-publish-plugin`:

    ./scripts/dryrun.ps1     # build all targets, validate the pipeline, upload NOTHING
    ./scripts/publish.ps1    # build all targets, then publish to CurseForge (asks to confirm)

The upload token is read from the `CURSEFORGE_TOKEN` environment variable, or `curseforge.token` in your user-level `~/.gradle/gradle.properties` (never commit it). The numeric `curseforge.projectId` lives in `gradle.properties`.

## How it works

The mod is Mixin-based and hooks JEI's own internal classes (`@Pseudo` mixins with `remap = false`). Before a hook is applied, `JeiOptMixinPlugin` checks the installed JEI's bytecode for the exact members and call shapes it needs; a hook whose target has changed stays off. Every hook also checks its config flag (and the master `enabled`) first; when a flag is off the hook is inert and JEI runs unchanged.

### Budgeted ingredient filter build (`asyncIngredientFilter`)

`IngredientFilterMixin` targets JEI's `IngredientFilter` (the ten-argument constructor; `IngredientFilterIncrementalMixin`, `IngredientFilterFactoryMixin` and `IngredientFilterDirectSearchMixin` cover the later constructor shapes, and `JeiOptMixinPlugin` applies exactly one of them):

1. **Skip the constructor's eager indexing.** Depending on the JEI build, an injector replaces JEI's per-ingredient insertion or its whole-search construction with an empty search while the dedicated startup path is active.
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

JEI creates a recipe bookmark's category icon while it lays out the bookmark list, and creating the
icon reads the published runtime. Another mod can trigger that layout before publication, for example
by refreshing the bookmark list from a container screen right after the player rejoins a world.
`JeiRecipeBookmarkIconGuardMixin` returns a placeholder of the same size in that case; JEI's own icon
is created on the placeholder's first draw after the runtime is published.

### Experimental recipe ingredient pre-resolution (`parallelVanillaRecipes`)

`VanillaRecipesMixin` targets JEI's `VanillaRecipes`:

- During the first asynchronous startup, `VanillaRecipeWarmup` checks the recipe count against `parallelThreshold`. If the work splits into at least two chunks, the startup thread and workers resolve ingredient tags before JEI validates the recipes.
- JEI keeps control of validation, ordering and registration. Leaving the world cancels queued work and releases the startup thread.
- Modded `Recipe` implementations and ingredient caches may perform mutable or main-thread-only work. The feature therefore defaults off and should only be enabled after testing the target modpack.

### Shared recipe lookups

Each supported JEI reverse map owns its entries. A UID with one recipe stores that reference directly.
UIDs that receive the same recipe objects in the same order can share an array, each with its own
visible length. A different next recipe splits the sequence. JEI retains its ingredient enumeration,
runtime visibility rules and the original lookup order. Unknown map layouts use JEI's implementation.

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

## Development and AI assistance

Just Enough Threads is developed with the help of AI coding agents. The maintainer and the agents
split the work as follows.

### Maintainer

- **Architecture and key decisions.** One dedicated thread runs JEI startup serially, plugin
  callbacks never run concurrently, each start has a cancellable generation, and the runtime is
  published atomically on the client thread. Every optimization has its own switch and falls back to
  stock JEI when JEI's internals differ.
- **Optimization design.** What to optimize, the design of each optimization, its defaults, and
  approval of every change.
- **Real-world testing in SenDimsBanForges (SDBF).** Releases run in this large production modpack,
  and its logs drive the fixes. SDBF found problems that development clients and automated checks
  missed:
  - a key press reaching JEI's input listeners before its runtime was published (fixed in 0.9.1);
  - a production-only method name that left the 0.13.5 task-pump guard switched off (fixed in
    0.13.6; a later SDBF launch confirmed the guard applied in production);
  - fuel recipe compaction failing on optimized JEI 15.74 builds, and a recipe callback removing
    runtime ingredients off the client thread (fixed in 0.14.7);
  - JEI failing to start when another mod replaced the game's text layout engine (fixed in 0.14.8).

### AI agents

Working from the maintainer's designs, the agents did the hands-on work:

- **Code:** the startup runtime (executor, generations, client-tick work queue), configuration and
  diagnostics, the loading progress panel, the budgeted ingredient filter build for each JEI filter
  shape, the tooltip search pipeline, the recipe compaction and cache implementations, the plugin
  thread-routing rules, and bug fixes.
- **Mixins:** the injectors; the bytecode checks in `JeiOptMixinPlugin` that pick exactly one variant
  per JEI build; adaptations to changed JEI internals (JEI 15.48 anvil, 15.49 grindstone, 19.56
  config values, 15.74 optimized bytecode, Lucene search); and the optional third-party integrations
  with all-or-nothing contracts.
- **Cross-platform:** the Stonecutter build for Forge 1.20.1 and NeoForge 1.21.1, the 26.1.2 port
  (ModDevGradle, Java 25, JEI 29), production and development names, loader differences, and the
  publishing scripts.
- **Testing and performance verification:** the regression suites, bytecode checks against released
  JEI and third-party jars (30 JEI releases for 0.14.7), compatibility test scripts and
  development-client runs, benchmark and memory-study tooling, ATM9 measurements, and log analysis,
  including the SDBF logs.

### Outside contributions

- PR #5 by Mysticpasta1 added parallel plugin dispatch; it was removed in 0.8.0.
- PR #17 by Hans guards JEI 19.57+ overlay rendering until the runtime is published.
- The JEED effect-click guard follows the narrow design from JEED pull request 77.
- Bug reports from players.

## 开发与 AI 协作

Just Enough Threads 在 AI 编程代理的协助下开发。维护者与 AI 代理的分工如下。

### 维护者

- **架构与关键决策。** 由一条专用线程串行执行 JEI 启动，插件回调绝不并发，每次启动都有可取消的代际，
  runtime 在客户端线程上原子发布。每项优化都有独立开关，JEI 内部结构不符时回退到原版 JEI 的行为。
- **优化方案设计。** 决定优化什么、每项优化的方案与默认值，并审批每一项改动。
- **在 SenDimsBanForges（SDBF）中的实际测试。** 每个版本都在这个大型实际整合包里运行，修复以它的日志为依据。
  SDBF 发现了开发客户端和自动检查都没有发现的问题：
  - JEI 的 runtime 发布前，按键事件已经进入它的输入监听器（0.9.1 修复）；
  - 一个只在正式环境出现的方法名让 0.13.5 的任务泵守卫没有生效（0.13.6 修复，之后一次 SDBF 启动确认守卫已在正式环境生效）；
  - 燃料配方压缩在经过优化的 JEI 15.74 构建上失效，以及一个配方回调在客户端线程之外移除运行时物品（0.14.7 修复）；
  - 其他模组替换了游戏的文字排版引擎后，JEI 无法启动（0.14.8 修复）。

### AI 代理

AI 代理按照维护者的设计完成具体工作：

- **代码：** 启动运行时（执行器、代际、客户端 tick 任务队列）、配置与诊断、加载进度面板、针对各种 JEI
  过滤器结构的分批索引构建、tooltip 搜索管线、配方压缩与缓存的实现、插件线程路由规则，以及各项 bug 修复。
- **Mixin：** 各个注入器；`JeiOptMixinPlugin` 中为每个 JEI 构建只选用一种变体的字节码检查；对 JEI 内部变化的适配
  （JEI 15.48 铁砧、15.49 砂轮、19.56 配置值、15.74 优化后的字节码、Lucene 搜索）；以及采用「全有或全无」契约的可选第三方集成。
- **跨平台：** Forge 1.20.1 与 NeoForge 1.21.1 的 Stonecutter 构建、26.1.2 移植（ModDevGradle、Java 25、JEI 29）、
  正式环境与开发环境的名称、加载器差异，以及发布脚本。
- **测试与性能验证：** 回归测试套件、对已发布的 JEI 与第三方 jar 做字节码检查（0.14.7 覆盖 30 个 JEI 版本）、
  兼容性测试脚本与开发客户端实测、基准测试与内存研究工具、ATM9 测量，以及日志分析（包括 SDBF 的日志）。

### 外部贡献

- Mysticpasta1 的 PR #5 加入了并行插件分派，已在 0.8.0 移除。
- Hans 的 PR #17 在 runtime 发布前保护 JEI 19.57+ 的界面渲染。
- JEED 效果点击守卫沿用了 JEED PR 77 的窄范围设计。
- 玩家提交的问题报告。

## License

All Rights Reserved.

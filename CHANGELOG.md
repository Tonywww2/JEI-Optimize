# Changelog

All notable changes to Just Enough Threads are documented in this file.

This project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## 0.15.3

### Improved

- JEI can now use spare time before the FPS limiter to build the search index.
  At high FPS caps, JET uses shorter batches and reduces the time that category
  registration and sidebar updates spend waiting for the next tick.
- JET prepares some search terms during recipe registration and sorts the initial
  item list in the background. It checks the visible items and sort order before
  showing the sidebar.
- JEI runs startup callbacks in order across multiple ticks and combines repeated
  sidebar refreshes. Individual mod callbacks can still cause frame spikes.
- Reduced memory use for shared recipe lists and repeated work when supported
  KubeJS scripts hide items. Improved recipe registration for large modpacks.

### Configuration

The new scheduling and indexing options are enabled by default. No config reset
is needed. If frame times get worse during startup, set `frameSlackScheduling`
to `false` under `[async]` in `config/justenoughthreads-client.toml` and restart
the client.

### 中文更新说明

- JEI 可以利用限帧前的空闲时间构建搜索索引。高帧率下采用更短的批次，减少分类注册和侧栏更新等待下一个 tick 的时间。
- 注册配方时提前准备部分搜索词，在后台完成初始物品列表排序，并在显示侧栏前核对可见物品和排序结果。
- 按原顺序分批执行启动回调，合并重复的侧栏刷新。单个模组的耗时回调仍可能造成卡顿。
- 降低共享配方列表的内存开销，减少受支持的 KubeJS 脚本隐藏物品时的重复计算，优化大型整合包的配方注册。

上述调度和索引优化默认开启，无需重置配置。如果启动时卡顿加重，可将
`config/justenoughthreads-client.toml` 中 `[async]` 下的 `frameSlackScheduling`
设为 `false`，然后重启客户端。

## 0.15.2

### Improved

- Each distinct tooltip text is now stored once in the search index. In ATM9 this cut about
  1.5 seconds of client thread work and 60 MiB of memory. It applies to JEI 15.20, 19.25 and
  19.27, and to the optional `tooltipSearchIndex`. Search results are unchanged.
  The pinyin search storage of Just Enough Characters is covered too, also with JEI 15.48+, 19.42+
  and 29.43+. Storages of other mods are left alone.

### Configuration

Set the JVM argument `-Djet.tooltipTextDedup=false` to restore JEI's original tooltip storage.

## 0.15.1

### Improved

- Supported JEI versions can share matching recipe lists across ingredients. Each ingredient
  keeps its own recipe order and receives new entries independently.
- Search indexing now shares the remaining tick budget among queued tasks and adjusts batch
  sizes using recent processing times and queue pressure.
- Small search indexes can finish within the current tick. Large Lucene indexes can flush
  in stages. Custom search providers no longer receive synthetic queries.
- Reduced temporary allocations while processing configuration paths, MezzConfig descriptions
  and component checks on compatible Placebo versions.
- MineColonies can reuse failed tool checks for unchanged plain items within a job.
  Custom actions and mining-level sorting are preserved.

### Fixed

- Restored missing Sophisticated Storage crafting recipes when another mod supplies a
  dynamic recipe without a static result.
- Celestial Forge reinforcement caches release their lock before running item callbacks.
  Reloading resources or disconnecting clears the cache.

### Configuration

Both new optimizations are enabled by default. Startup time and CPU usage vary by modpack.
To restore JEI's original recipe storage, set `syncOptimizations.sharedRecipeIndex` to false
and restart the client. Set `async.adaptiveScheduling` to false to restore fixed scheduling.

## 0.15.0

### Improved

- Deferred indexing now checks ingredient visibility once on supported JEI constructors.
  Lightweight search storages can finish in pairs when the tick budget allows.
- Reduced allocations during menu simulation and tooltip indexing. Representative item
  selection stops early once it has enough known item families.
- Reused plugin IDs and recipe accessors during registration. Mixin compatibility checks
  now release their cached class data once selection finishes.
- Legacy recipe screens update visible layouts through JEI. Cached pages no longer run
  transfer and bookmark checks every tick.

### Fixed

- Reloading resources during indexing now refreshes the complete search and its element cache
  before the sidebar becomes available. Repeated changes during tooltip fallback no longer
  exhaust the restart limit.
- A failed deferred search write now retries once with a fresh JEI search while the
  original world connection is active. Cancelled builds stay cancelled.
- Early JEI builds such as 15.20.0.111 retain their native search when their insertion
  methods differ. This prevents a startup failure on these builds.
- Fuel grouping preserves different stack counts and item data. When JEI rejects a legacy
  layout, JET keeps a placeholder and hides that recipe from subsequent lookups.
- Cancelling recipe warmup or changing worker counts now releases queued tasks. Disconnecting
  clears brewing data, cached tools and pending registration counts.
- Nutritional recipe grouping preserves fluid and container data. Recipes with unsupported
  inputs or non-unit quantities keep their original entries.
- Tool scans reuse a classification only when the mining level checks the same unchanged
  stack again. Builds that evaluate a separate predicate skip this cache.
- Synchronous startup no longer leaves background timing active. Version diagnostics accept
  build metadata and safely handle malformed versions.
- JEI no longer reports a slow GUI plugin while Just Enough Threads builds the ingredient index
  across client ticks. Later plugins still wait for the complete index.
- Compatibility checks skip absent optional integrations without logging missing-class
  stack traces. The client-side data wait hook now checks for the timed wait before applying.

## 0.14.10

### Fixed

- Evolved Mekanism machine recipes now appear in JEI during asynchronous startup. Its recipe
  registration runs on the client thread so it can remove hidden ingredients before adding recipes.

## 0.14.9

### Fixed

- Compact anvil and grindstone recipes work again on NeoForge 1.21.1. JEI 19.27.0.350 and later changed
  the anvil enchantment check, and JEI 19.36 and later changed the grindstone generators, so both
  optimizations had been switching themselves off and JEI generated every combination. Both earlier
  and later JEI 1.21.1 shapes are now recognized.
- Generated per-food fluid recipes are compacted on NeoForge 1.21.1 again. The supported tech mod moved
  its JEI integration in its 1.21.1 releases, so the compaction written for its 1.20.1 releases never
  applied there. Foods with the same fluid output and leftover container now share one recipe page.
- Compatibility checks no longer warn about optimizations that do not apply. A recipe-extension fix
  that targets a JEI 1.20.1 helper, a duplicate-subtype guard for a mod release that no longer
  duplicates, and the 1.20.1 fluid-recipe compaction on NeoForge now log at debug level instead.
- JEI no longer crashes with "Jei Runtime has not been created yet" when another mod refreshes the
  bookmark list while JEI is still loading, for example from a container screen right after the player
  rejoins a world. JEI creates a recipe bookmark's category icon while it lays out the bookmark list,
  and that needs the published runtime. Until the runtime is published, recipe bookmarks use a
  placeholder of the same size; JEI's own icon is created on the first draw afterwards.

## 0.14.8

### Changed

- High-frequency profiler and client-task guards identify the JEI startup thread through a volatile
  thread reference, avoiding thread-local lookups. The reference remains active until the startup
  task exits, including cancellation cleanup, and is released before its executor is retired.

### Fixed

- JEI no longer fails to start when another mod replaces the client font's text measurement with a
  render-thread-only layout engine. Category registration measures text while building category
  screens, so it now runs on the client thread whenever the client font does not use vanilla text
  measurement. Packs with vanilla text measurement keep it on the startup thread.

## 0.14.7

### Added

- Budgeted ingredient indexing for JEI builds that create their element search directly with Lucene
  storage (JEI 15.73+, 19.68+ and 29.51+). The filter starts with an empty search, ingredients are
  added on client ticks, and each search storage writes its queued index on its own tick before the
  sidebar is published once. The hidden-state rule now comes from JEI, so hidden ingredient types
  stay hidden. A failed build publishes JEI's synchronous search over the full ingredient list.
  Older JEI builds keep their existing indexing variants.
- Budgeted ingredient indexing for every remaining JEI filter shape on Minecraft 1.20.1 and 1.21.1:
  JEI 15.24-15.72 and 19.42-19.67, whose filter constructor builds the whole search in one factory
  call, and JEI 19.37-19.39, which still add ingredients one at a time. Previously only 26.1.2 used
  the factory variant, and these builds built their full search in one blocking step. JEI's
  low-memory search setting keeps the synchronous build on all of them.
- Bulk search builders stay open until the budgeted build has added every ingredient on JEI builds
  that build storages in a separate helper (15.66-15.72, 19.60-19.67, 29.46-29.50), as they already
  did on builds that build them in the search constructor.

### Fixed

- The budgeted build on Minecraft 26.1.2 applies JEI's own hidden-state rule, so ingredient types
  hidden in JEI's settings no longer reappear once the sidebar is published.
- Fuel recipe compaction captures its ingredient manager at method entry. Optimized JEI 15.74
  builds reuse that argument slot before returning, which previously disabled compaction with an
  `IncompatibleClassChangeError`.
- One more recipe callback that removes runtime ingredients now runs on the client thread, using the
  same built-in routing as the existing rules. Existing configurations need no change.

### Compatibility

- Regression checks now reject any JEI-targeting handler that reads target arguments after method
  entry unless that handler has a reviewed bytecode check. Released JEI archives are checked for
  argument slot reuse before the anvil, grindstone and recipe extension handlers that still read them.
- The compatibility test runner also stops on linkage, verification and JET fallback errors.

### Validation

- All three targets built and passed 41 regression suite executions in total.
- 30 released JEI archives (15.20-15.74, 19.27-19.70 and 29.43-29.53) passed the filter, builder,
  storage and argument slot checks, and each enables exactly one filter variant: the ten-argument
  one on 15.20-15.21 and 19.27-19.36, the incremental one on 19.37-19.39, the factory one on
  15.24-15.71, 19.42-19.64 and 29.43-29.47, and the direct one on 15.74, 19.69-19.70 and 29.53.
- Development clients with JEI 15.59.0.212 and 15.71.0.224 (Forge 1.20.1), 19.38.0.367, 19.54.0.429
  and 19.64.0.455 (NeoForge 1.21.1), and 29.43.0.107 and 29.47.0.111 (26.1.2) published the sidebar
  from the budgeted build without errors. The factory builds kept three bulk builders open and
  sealed them in 3-26 ms in total; both 26.1.2 clients drew the sidebar and completed 120 searches.
- On a warm Forge 1.20.1 client with JEI 15.59.0.212 and 2,641 ingredients, JEI's blocking
  filter step took 153 and 215 ms with the budgeted build, against 231 and 336 ms without it in
  alternating runs. The remaining index work, about 600 ms, ran over client ticks; the longest
  tick was 36-41 ms, against 37-46 ms without it.
- A Forge 1.20.1 development client with JEI 15.74.0.232 published the sidebar from the budgeted
  build without fallback. JEI's on-thread filter step fell from 583 ms in the previous run of the
  same world to 140 ms; the seven storage flushes took 282 ms in total, 258 ms at most per tick.
  Fuel compaction reduced 336 pages to 19.
- A NeoForge 1.21.1 development client with JEI 19.70.0.468 also published without fallback
  (seven flushes, 219 ms in total) and compacted 248 fuel pages to 13.
- JEI 15.74's own Lucene and shared-key storages flushed their queued entries through the public
  search method and returned correct results afterwards. The flush token matched nothing.

## 0.14.6

### Fixed

- Match the exact catalyst-registration method descriptor so JEI 15.74's additional overloads
  do not cause an `InvalidInjectionException` during startup.
- Avoid reading reused argument slots in optimized JEI bytecode at method returns. Recipe timing
  captures its diagnostic values at entry, anvil menu updates use the returned menu, and callbacks
  no longer capture unused arguments. Enchantment representative filtering skips false/error
  returns that may overwrite argument slots, preventing `VerifyError` failures.
- Restore startup rendering protection on JEI 19.57 and newer by selecting verified legacy or
  modern GUI callbacks. Overlay preparation and drawing wait for runtime publication, while
  Minecraft 26.1.2 retains its separate rendering guard.

### Compatibility

- JEI 15.74's Lucene search retains its native implementation when the optional JET indexing
  interfaces do not match. Compatibility checks continue to cover older JEI releases.
- The compatibility test runner recognizes legacy, Baked Substring and Lucene search dependencies
  and stops immediately after a plugin, Mixin or linkage failure.

### Validation

- All three Minecraft targets built and passed 38 regression suite executions in total.
- Released JEI 15.21, 15.62, 15.74 and 19.64 archives passed callback and rendering ABI checks,
  including reused argument slots, additional overloads and native-index fallback.
- An isolated Forge 1.20.1 development client completed JEI 15.74.0.232 startup with MezzConfig
  0.6.3, recipe timing and catalyst-registration diagnostics enabled.

## 0.14.5

### Added

- Optional `diagnostics.memoryDiagnostics` startup sampling for all three Minecraft targets.
  Reports whole-JVM observed heap use, committed heap, non-heap use and GC collection count/time
  changes without requesting garbage collection. The sampler ends on completion or cancellation,
  and an obsolete startup cannot end a newer generation's sampler.
- Reproducible full-pack memory comparison tooling with JFR, NMT, live-object histograms and
  isolated test worlds. Tooltip benchmark queries can select the runtime's prefix.

### Fixed

- Match the verified legacy JEI 15/19 grid listener when coalescing startup layout notifications.
  Batch visibility changes now refresh each sidebar grid once after runtime callbacks finish,
  avoiding repeated filtering and sorting of the full ingredient list during bulk item hiding.
  Data changes and non-grid listeners keep their original order; unknown listener ABIs retain
  native behavior.

### Validation

- All three Minecraft targets built and passed 36 regression suites in total. Actual JEI 15/19
  archives passed the legacy listener ABI checks, including rejection of unknown side effects.
- Compared loading memory in full Minecraft 1.20.1 and 26.1.2 modpacks. In the single ATM9
  before/after run, the fix reduced estimated cumulative allocations by 88.4% and GC collections
  by 82.4%; post-GC live heap remained approximately 4.09 GiB. See
  [the memory study](docs/memory-study-2026-10-13.md) for conditions and limitations.
- Verified both new features in the Minecraft 1.21.1 development client: startup memory sampling
  completed, 512 ingredient hide/restore operations preserved the final count and coalesced into
  one grid refresh, and the sidebar completed 120 search calls. Diagnostic fixtures are excluded
  from all release JARs.

## 0.14.4

### Added

- Minecraft **26.1.2** support targeting **NeoForge 26.1.2.109**, **JEI 29.43.0.100+** and **Java 25**.
  Added a separate ModDevGradle build while retaining the existing Forge 1.20.1 and NeoForge 1.21.1 targets.
  The minimum JEI dependency is configured separately from the compile version, **29.43.0.107**.
- Adapted ingredient indexing to JEI 29's exact filter and native search constructors, GUI extraction
  and input events, recipe registration, and anvil, grindstone and fuel generation APIs.
- Preserved object UID equality during recipe compaction and retained custom ingredient predicates
  when an ingredient cannot be flattened safely. Category UI registration runs on the client thread
  to accommodate Minecraft's font texture uploads.

### Fixed

- Known recipe callbacks that mutate runtime ingredients now run on the client thread. On Minecraft
  26.1.2, ritual recipe text layout also runs there so font measurement can upload glyphs safely.
  These built-in rules apply to existing configurations without changing `mainThreadPlugins`.

### Validation

- All three targets built and passed their regression suites, including the built-in plugin thread
  policy. The 26.1.2 target was tested with **JEI 29.43.0.107** and checks the actual JEI 29 release
  archive, including constructor gates and native builder/query comparisons. The installed
  **JEI 29.43.0.106** archive also passed the ABI checks.
- A fresh 26.1.2 client world completed startup, displayed the inventory sidebar, and ran 120 search
  calls with both native indexing and the optional tooltip index. Tooltip validation also passed.
  These runs used JEI and its required dependencies. The new recipe callback routing rules have
  regression coverage; the updated build has not been retested in the full modpack.

## 0.14.3

### Fixed

- **Changing dimensions during asynchronous indexing no longer leaves the sidebar stuck publishing.**
  Native filter publication checks the client connection and startup generation instead of the
  dimension's `ClientLevel` instance. Tooltip builds refresh their world/player context through
  the existing native fallback. Failed or cancelled filter publication also completes the runtime
  publication wait, and late progress callbacks cannot revive a finished or failed startup.
- **Plugin callback routing now wraps the `PluginCaller` callback argument.**
  Timing and thread routing run when the callback is invoked. Skipped callbacks do not enter
  these operations, while invoked callbacks retain their client-thread policy, plugin context,
  and cleanup. The compatibility check verifies the concrete static callback method and its
  descriptor.

### Validation

- Both loader builds and regression suites passed with the affected instance's JEI
  `15.21.0.148`; final remapped JARs also passed its ABI checks. An isolated test executing
  the actual publication code reproduced the unfinished wait with the original bootstrap,
  then passed with the fix for dimension changes, disconnects, build cancellation, indexing,
  sealing, installation and refresh failures, resource changes, and stale generations.
  Client session objects and index production were fixtures; client-world validation is pending.
- Both loader builds and regression suites passed. Final remapped JARs passed callback ABI
  checks against JEI `15.20.0.120` and `19.57.0.450`.
- Headless callback composition checks passed in both configuration orders, covering skipped
  callbacks, single execution, and phase-title preservation. Game routing services were isolated
  for this check; full client-world validation is pending.

## 0.14.2

### Fixed

- **JEI 19.56/19.57 no longer enables an incompatible native search builder Mixin.**
  The packaged injection targets `ElementSearch(ElementPrefixParser)`, while newer JEI
  versions use a three-argument constructor. The compatibility check now requires the
  builder call inside the exact injection constructor, instead of accepting any constructor.
  Unsupported versions log the skipped optimization and retain native storage. This fixes
  the `JeiNativeSearchBuilderMixin` injection failure reported in GitHub issue #10.
- **Budgeted ingredient-filter construction also verifies its exact constructor target.**
  A retained `createElementSearch` factory no longer enables injections into a removed
  constructor. Newer constructor shapes use JEI's native filter construction.

### Validation

- Both loader builds and all regression suites passed. The final remapped JARs passed
  constructor/tooltip ABI checks against released JEI `15.20.0.120`, `19.57.0.449`, and
  `19.57.0.450`. The constructor regression fails against the original JET `0.14.1` JAR.
  The affected user's complete modpack has not been tested in a client world.

## 0.14.1

### Fixed

- **Opening the inventory during asynchronous JEI startup no longer constructs recipe
  bookmark icons before the runtime exists.** JEI15.59's `updateForScreenRender` updates
  bookmark layout before drawing and previously bypassed the render guards, causing
  `IllegalStateException: Jei Runtime has not been created yet.` Render preparation,
  screen initialization, and drawing now require both completed startup and an existing
  runtime. A verified read-only accessor also supports older JEI versions without an
  optional runtime getter; failed or cancelled startup cannot expose a missing runtime.
- **Coalesced startup layout refreshes now run after runtime publication.** Plugin callbacks
  retain their serial order, then the runtime is installed, then pending grid layouts are
  refreshed on the same client-thread task. Failed/stale publication discards pending
  refreshes. Bookmarks and ingredient data are not deleted or modified by the guard.

### Validation

- Both loader builds and regression suites passed, along with ABI checks against five
  released JEI versions. An isolated Forge JEI `15.59.0.212` client-world test opened the
  inventory during startup, verified saved recipe bookmarks were displayed after publication,
  and completed 120 queries. The originally affected full modpack, manual resource reload,
  and world switching have not been retested.

## 0.14.0

### JEI Compatibility

- **Updated compatibility for Forge JEI `15.59.0.212` and NeoForge JEI `19.56.0.441`.**
  Both exact releases passed client-world tooltip query comparisons and complete-index
  publication checks during development. The NeoForge test used NeoForge `21.1.238` and
  MezzConfig `0.5.6`. These checks do not imply support for every newer JEI or modpack.
- **JEI 19.56's MezzConfig migration no longer silently disables the supported search path.**
  Tooltip mode, advanced-tooltip settings, and low-memory settings now support the verified
  `IConfigValue` interfaces alongside older getters. SearchMode package changes, prefix
  metadata, stock storage types, and Forge/NeoForge `findElement` return signatures are
  handled explicitly instead of assuming the older JEI ABI.
- **Production resource-reload hooks recognize both mapped and development names.**
  Feature-specific ABI checks run before injection; unsupported search implementations retain
  the native path. Published filter reloads still use JEI's synchronous rebuild.
- **Older tested JEI branches remain covered.** Forge `15.20.0.120`, Forge `15.48.0.179`,
  and NeoForge `19.27.0.340` passed tooltip query/publication regression checks. Each
  optimization still requires its own matching ABI, not just a matching version number.

### Fixed

- **Large startup-time ingredient removals no longer repeatedly rebuild the JEI sidebar on
  supported modern Forge versions.** TConstruct and KubeJS could trigger a full visible-list
  filter/sort for each removed item while runtime callbacks blocked the client thread.
  JEI's own grid-layout notifications are now coalesced until those startup callbacks finish,
  before runtime publication. Visibility changes, cache invalidation, third-party listeners,
  and explicit queries remain immediate. Unknown grid-listener shapes are not patched.
- **The default ingredient-filter budget now reaches the actual GUI registration path even
  with tooltip indexing disabled.** Earlier code checked for the dedicated startup thread
  while GUI construction was already on the client thread, leaving a synchronous full-index
  build despite the enabled filter options. GUI registration now submits the budgeted build
  and returns; only the startup thread waits for the complete result.
- **Modern native builds retain JEI's bulk search builders.** Creating an empty baked index
  and then adding every initial ingredient had populated its mutable suffix-tree overflow,
  increasing startup waiting and query costs. Verified stock builders now receive the initial
  data and are sealed on client ticks before publication; later additions retain native behavior.
- **Blue Skies and Delightful recipe registration are explicitly routed to the client thread.**
  Their calls to JEI's runtime ingredient-removal API previously failed its thread assertion
  on `justenoughthreads-start`. Plugin execution remains serial, with no partial-call retries.
- **MineColonies core tool-scan caching no longer depends on optional MineColonies Tweaks.**
  The earlier combined gate disabled the core cache when Tweaks was absent. The two core hooks
  and the optional Tweaks hooks now have separate dependency checks. This repairs activation;
  the tested ATM9 instance without Tweaks recorded zero cache hits, so no cache speedup is claimed.
- **MineColonies JEI attribute calculations no longer abort on duplicate modifier UUIDs.**
  The temporary calculation now uses Minecraft's equipment remove-then-add rules instead of
  throwing and returning an incorrect zero attribute value. The fix is limited to MineColonies
  JEI recipe registration, does not change player or citizen attributes, and is controlled by
  `syncOptimizations.fixMineColoniesAttributeModifiers=true`. In the tested Forge ATM9 instance,
  the previous 104 attribute warnings and duplicate-modifier exceptions fell to zero.
- **Iron's Spells compaction no longer activates only half of its required hooks.** The maker,
  recipe fields/getter, tuple constructor, spell APIs, and scroll holder now share one exact
  compatibility gate. ATM9's `3.4.0.11` keeps its original recipes without entering the failing
  compactor; the local Forge and NeoForge `3.16.3` JAR contracts remain accepted. This is not
  an implementation of compaction for the older recipe format.

### Added

- **Experimental tooltip search indexing, disabled by default.** `async.tooltipSearchIndex`
  captures strings on the client thread and builds an ordinal-only native suffix index on a
  single worker writer. Bounded batch/byte queues provide backpressure without client waits;
  submitting 128 elements no longer forces a tick boundary when budget and capacity remain.
  Results publish only when complete. Cancellation has an independent writer-stop signal,
  and failure discards the candidate before a complete native fallback is built.
- **Build-local tooltip replay cache and optional differential checks.**
  `syncOptimizations.tooltipStringCache=true` permits up to 16 MiB of estimated replay-cache
  entries; this is not a cap on total index memory. No disk or cross-world cache is used.
  `diagnostics.tooltipSearchMetrics=false` enables query comparisons when turned on and may
  repeat tooltip calls on cache misses; keep it off for performance measurements.

### Validation and Limitations

- **Focused tests supplement real client runs again.** Both loader builds include capture,
  cancellation, queue, publication, storage, ABI, and attribute tests. The Forge attribute
  test reproduces the original failure and compares 200 mixed-operation cases with Minecraft.
- **Startup measurements distinguish getter, native add, worker, client-tick, and frame time.**
  Tick timing alone missed work blocking the Render thread outside `Minecraft.tick`; frame
  intervals crossing publication are now included in every overlapping measurement window.
  Runtime publication is not treated as the first visible sidebar frame. Completed JFRs are
  archived separately from active recordings, and plugin/linkage failures invalidate stability runs.
- **Large-pack results are targeted regression evidence, not a general speedup guarantee.**
  One ATM9 follow-up reduced runtime callback delivery from about 165 seconds to 6.06 seconds
  and the longest measured frame interval from 165.73 seconds to 7.99 seconds. However, JEI
  startup still took about 204 seconds and vanilla-category recipe registration about 65 seconds.
  No matched JET-disabled baseline or five-pair A/B series has established overall improvement.
- **Known third-party failures remain.** UtiliTiX's removed JEI field/category dependency and
  Apotheosis socketing recipe-layout errors are not fixed by this release. Full large-pack
  reload, cancellation, second-world, and dynamic-update acceptance remains incomplete.
  Tooltip indexing stays opt-in; no stability claim is based solely on JEI reaching startup completion.

## 0.13.8

### Fixed

- **MineColonies Tweaks equipment classification is reused while MineColonies generates JEI tool
  recipes.** A thread-confined, one-entry identity cache now reuses Tweaks' final equipment result
  when MineColonies immediately classifies the same stack again for its mining level. When Tweaks
  has no non-empty blacklist/custom-tool tags and no registered custom tool types, its otherwise
  empty rule checks are skipped. Any configured rule keeps Tweaks' original path. The optimization
  exists only around `ToolRecipeCategory.findRecipes`, preserves every recipe, and activates only
  when the complete MineColonies and Tweaks call-site ABI matches.

## 0.13.7

### Fixed

- **Large GTCEu recipe categories are registered with JEI in bounded, ordered batches.** GTCEu
  `7.2.0` previously created a complete immutable list before JEI allocated another accepted-recipe
  list and populated its ingredient indexes. Categories larger than 8192 recipes now avoid both
  full-size transient lists while preserving every recipe, original iteration order, and JEI focus
  index. The optional Mixin requires the exact verified GTCEu method and call-site ABI; unknown
  versions keep GTCEu's original registration path.

## 0.13.6

### Fixed

- **The Client task-pump guard now activates in production Forge 1.20.1.** Version `0.13.5`'s
  Mixin refmap correctly targeted `m_7245_()Z`, but its separate pre-application ABI check only
  recognized the development name `pollTask()Z` and disabled the guard before injection. The gate
  now accepts either verified name with the exact descriptor and logs the selected production ABI.

## 0.13.5

### Fixed

- **The asynchronous JEI startup thread can no longer consume Minecraft Client tasks.** A guarded
  `BlockableEventLoop.pollTask` call returns without dequeuing only when the receiver is the
  Minecraft client and the caller is `justenoughthreads-start`. The Render thread remains the sole
  queue consumer, preventing the wrong-thread reschedule storm and concurrent empty-queue removal
  seen in the reported JEI `15.49.0.199` crash.
- **JEI compatibility runs now reject standalone-incomplete `-unshaded` artifacts.** Plain runtime
  version overrides select Maven's complete default jar, verify the relocated Baked Substring class
  on Forge, and record the exact loaded artifact and configuration hashes for both loaders.

### Diagnostics

- **The first blocked Client task-pump attempt now records its complete stack and active JEI phase.**
  Plugin UID and class attribution remains available even when registration-count diagnostics are
  disabled; later attempts are rate-limited to powers of ten.

## 0.13.4

### Fixed

- **JEI plugins that call main-thread-only APIs are selectively routed back to the client thread
  during asynchronous startup.** The default `async.mainThreadPlugins` list covers Alex's Caves,
  Experience Obelisk, Collector's Reap, Theurgy, and Productive Trees, resolving the wrong-thread
  failures reported in issues 6 and 7. Users can add a full JEI plugin ID or a mod ID to cover
  additional plugins. Callback order remains serial, and an unknown plugin UID fails safe to the
  client thread.
- **JEI's own thread-sensitive phases remain on the client thread without moving all of its work
  there.** Vanilla ingredient registration stays on the client thread because it enumerates
  creative tabs and invokes third-party callbacks; Forge and NeoForge GUI runtime construction
  stays there because it requests third-party tooltips. Expensive vanilla recipe registration
  remains on the dedicated startup thread.
- **Sophisticated Storage in Motion no longer registers Sophisticated Storage's 42 subtype
  interpreters a second time.** The compatibility hook skips only the shared subtype-table traversal
  after verifying that both plugins use the same exact call shape; all add-on-specific behavior is
  retained, and an incompatible update keeps its original behavior.

### Changed

- **Repository unit tests were removed in favor of real client startup validation.** Build tasks
  continue to verify compilation and packaging, while behavior changes are exercised against the
  affected released mod jars in isolated synchronous and asynchronous runtime environments.

## 0.13.3

### Fixed

- **JEI plugin callbacks once again run on the client thread during asynchronous startup.** This
  preserves JEI's original threading contract for ingredient removal, GUI registration, recipe
  extensions, and runtime callbacks while the remaining startup coordination stays off-thread.
  Async startup now automatically falls back to JEI's caller thread if the verified plugin-callback
  routing instruction is missing or ambiguous.
- **Unsupported crafting recipes no longer generate hundreds of false broken-recipe errors in JEI
  15.48 and newer debug logs.** JEI's unhandled-recipe diagnostic rebuilt the layout after
  `isHandled` had already rejected it, causing `getRecipeExtension` to throw. The guarded diagnostic
  now reports a side-effect-free class/category summary; genuine layout and indexing failures keep
  JEI's original detailed error path.
- **Sophisticated Storage shulker recipe extension reuse now updates JEI's identity cache.** The
  wrapper and its composed recipe can no longer disagree between `isHandled` and `setRecipe`, and
  the complete helper/accessor ABI is checked before either Mixin is applied.
- **Anvil, grindstone, and SFM recipe-generation contexts now have deterministic cleanup.** Plugin
  callback cleanup runs in `finally`, generation teardown clears all temporary state, and related
  multi-Mixin features require their complete ABI with mandatory critical injections.
- **Thermal Stirling Dynamo fuel compaction now obtains recipe IDs through Minecraft's mapped
  `Recipe` interface.** Production Forge jars no longer attempt to reflect the development-only
  `getId` name, so Thermal fuel pages compact without falling back after a `NoSuchMethodException`.
- **Generator Galore 1.2.5 solid-fuel compaction now hooks its actual recipe-registration lambda.**
  The previous hook targeted `registerRecipes` even though its `addRecipes` calls were emitted in a
  synthetic helper, which allowed the optimization to miss silently.
- **Reflected Generator Galore, Mekanism, Tinkers, Iron Furnaces, and Thermal integrations now fail
  closed against verified complete ABIs.** Constructors, accessors, companion category methods,
  and exact JEI `addRecipes` call sites are checked as one feature before mandatory injections apply;
  incompatible mod updates retain their original recipes instead of partially enabling compaction.

## 0.13.2

### Changed

- **Ingredient-filter indexing now mutates one isolated search on budgeted client ticks.**
  Visibility, tooltip, tag, creative-tab, and color helpers stay on the client thread. The JEI
  startup thread only waits for completion, and the finished filter is published once.
- **Unused asynchronous preheat indexes have been retired.** Legacy `searchPreheat`,
  `snapshotChunking`, `sortPreheat`, `recipeFocusPreheat`, and `catalystPreheat` keys remain valid
  for config compatibility but can no longer allocate duplicate search or recipe indexes.

### Fixed

- **Legacy configs can no longer enable the duplicate prefix-search index.** The old index copied
  tooltip, tag, tab, color, name, and UID data into project-owned maps and could consume gigabytes
  in large packs alongside JEI's authoritative search tree.
- **A failed ingredient-filter build no longer allocates a second full search tree while the
  partial tree is still reachable.** Startup now fails visibly and releases the isolated tree.
- **JEI startup and compatibility caches have deterministic lifetimes.** The dedicated startup
  executor exits after each build, and generation caches are cleared both before a new start and
  during teardown so thread locals and prior-world item lists cannot remain rooted.
- **Celestial Forge aggressive previews no longer discard same-family items from small inputs.**
  Representative filtering now begins only after the complete match count is known to exceed the
  configured limit.
- **JEI 15.49.0.200 no longer bypasses grindstone representative limits.** JEI moved its
  `isItemEnchantable` call into a new `canEnchant` helper, which made the previous call-site Mixin
  silently miss and restored the full item-by-enchantment-by-level recipe expansion. Instruction-
  checked legacy and modern variants now cover both 15.49.0.199 and 15.49.0.200, and the selected
  critical injection must match exactly once.

## 0.13.1

### Changed

- **Ingredient-filter preparation is now client-tick budgeted, followed by JEI's native batch
  index build.** JEI and mod visibility helpers stay on the client thread, while async startup
  performs the indivisible search build on its dedicated thread. This avoids incrementally growing
  every search storage and prevents the index from overlapping the rest of JEI runtime allocation.
- **Celestial Forge reinforce inputs are pooled before the mod expands its wrapper ingredients.**
  Recipes with the same modifier-type set share one candidate scan, and aggressive mode stops as
  soon as both overflow and a complete representative set have been established.

### Fixed

- **Advanced Loot Info recipe registration waits for queued client-tick integrations before it
  consumes shared loot data.** This prevents its background JEI plugin from racing JEI Tetra's
  scheduled loot-data callback during integrated-server startup.
- **Prefix search never waits for an unfinished preheat index on the Render thread.** Queries use
  the ready snapshot index or immediately fall back to JEI's original search.
- **The startup stall watchdog reports live stacks while a plugin is still stuck.** It emits the
  first stack at the configured threshold and refreshes it every ten seconds, so a call that never
  returns still leaves actionable diagnostics.
- **JEI 15.20.0.119 and newer no longer receive one ingredient at a time from the deferred filter.**
  These versions retain a UID map alongside their search storages; extending all of them over many
  client ticks caused severe peak-memory growth in large packs. The deferred path now invokes
  JEI's own `addAll` or full-search factory exactly once.
- **Celestial Forge aggressive previews no longer discard same-family items from small inputs.**
  Representative filtering now begins only after the complete match count is known to exceed the
  configured limit.

## 0.13.0

### Added

- **Supported JEI versions use a generation-scoped brewing recipe index.** Repeated candidate
  lookups use recipe identity hashing and automatically restore JEI's scan if collection identity,
  size, or lifecycle generation diverges.
- **JEI 15.20 can create large recipe categories one visible page at a time.** A bounded layout
  cache avoids eagerly constructing thousands of widgets; affected categories skip
  bookmark/craftable-first sorting and can opt out independently.
- **Runtime diagnostics identify the installed JEI version and internal generation.** Verified
  boundaries distinguish JEI 15.20 legacy, 15.24-15.48.0.178 intermediate, 15.48.0.179 modern, and
  JEI 19+ paths while ASM member contracts remain the authority for applying mixins.

### Changed

- **Search extraction now runs in bounded client-thread chunks.** Workers coordinate publication
  and parallelize only immutable snapshot strings, so third-party tooltip code is not invoked from
  the pure ForkJoin pool. Failed derived prefixes fall back independently to JEI search, and a
  failed ingredient extraction is retried once on the client thread.
- **Worker execution is automatically sized and less intrusive.** `workerThreads=0` reserves two
  processors (clamped to 1-8), workers inherit the mod class loader and run one priority level below
  normal, and small immutable workloads remain sequential.
- **Supported Forge JEI builds batch hidden anvil and grindstone menu updates.** Intermediate slot
  updates are suppressed through a nested thread-local scope and the complete input pair is
  evaluated once.
- **Hot startup configuration is frozen per JEI lifecycle.** Feature-specific mixins with an
  explicit disabled setting are skipped before application, while runtime reloads receive a fresh
  generation snapshot.

## 0.12.0

### Added

- **Coverage-preserving recipe compaction now covers more JEI and optional-mod categories.** Fuel,
  Generator Galore solid fuel, Mekanism Nutritional Liquifier, Thermal Stirling Dynamo, Iron
  Furnaces generators, Ultimate Car workshops, Embers Dawnstone Anvil, and Tinkers casting recipes
  are compacted only when their complete displayed input/output relationships can be preserved.
- **Repeated optional-mod recipe generation is cached where compaction is not appropriate.**
  Celestial Forge reinforce previews, SFM Falling Anvil recipes, and Productive Trees stripper-tool
  ingredients use generation-scoped caches while retaining their original focus behavior.
- **Celestial Forge, Embers, and SFM have independent aggressive representative modes.** These
  opt-in modes default to off because they can remove direct focus hits for non-representative
  items. Their shared defaults retain three item families per group and 16 generic repair examples.
- **Tinkers' Construct can optionally prefilter high-cardinality item variants before JEI indexing.**
  The default-off filter covers `#tconstruct:modifiable` and `#tconstruct:parts` and accepts
  additional comma-separated item tags.
- **Optional integrations now have released-jar ABI contracts.** Missing mods are skipped quietly;
  an installed mod with an incompatible class, field, constructor, or method shape keeps its
  original JEI behavior instead of applying a partial optimization.

### Changed

- **Iron's Spells Arcane Anvil compaction now preserves parallel item, spell-scroll, and output
  relationships.** Representative recipes are selected before expensive output simulation instead
  of expanding each wrapper into the full item-by-spell-level matrix.
- **Lossless optional integrations are enabled by default, while every focus-reducing optimization
  remains opt-in.** Unproven parallel lists, incomplete coverage, or runtime integration failures
  fall back to the original recipes.

### Fixed

- **Inventory slots remain interactive while JEI loads with JEED installed.** The broad container
  mouse-event block has been replaced by an ABI-checked guard on JEED's effect-click callback. Only
  an effect activation that would read an unpublished JEI runtime is ignored; vanilla clicks,
  right-clicks and drags continue through the normal container path.
- **Celestial Forge cached ingredients can no longer be mutated through third-party preview code.**
  Cached inputs and results are deep-copied, and aggressive modes no longer reuse lossless cache
  entries.
- **Celestial Forge Item Reinforce no longer loses its main input and output slots.** Empty dynamic
  ingredients are treated as cache misses instead of being stored permanently, and cached entries
  are isolated by JEI generation so a reload cannot reuse stale slot contents.
- **Embers Dawnstone Anvil aggressive mode now applies to the actual generated display pages.**
  Legitimate recipes with an empty top ingredient no longer abort the whole compaction pass, and
  the 16-example repair limit is shared across singleton pages with the same recipe ID.

## 0.11.0

### Added

- **Generated anvil recipes now use coverage-preserving representative items by default.** Each
  enchantment retains examples for up to three distinct item families, while generic
  material-repair recipes retain up to 16 examples. Candidates are filtered before output-stack
  simulation to avoid generating the full item-by-enchantment matrix.
- **Generated grindstone recipes now use the same representative selection.** Each removable
  enchantment retains examples for up to three distinct item families, and generic self-repair
  recipes retain up to 16 examples on JEI versions that provide synthetic grindstone recipes.
- **Iron's Spells Arcane Anvil imbuing recipes are compacted when the mod is installed.** The
  item-by-spell-level matrix is reduced to a representative set while preserving every eligible
  item and every spell level. The integration has no hard dependency and falls back to unchanged
  recipes if the installed API is incompatible.
- **Representative recipe limits are configurable.** `optimizeAnvilRepresentatives`,
  `anvilRepresentativesPerEnchantment`, `anvilRepairRepresentatives`,
  `optimizeGrindstoneRepresentatives`, `grindstoneRepresentativesPerEnchantment`,
  `grindstoneRepairRepresentatives`, and `compactIronsSpellsImbuing` are available in the
  `jeiContent` section.

### Changed

- **Generated anvil recipes are retained by default instead of being completely hidden.**
  `disableAnvilRepairRecipes` and `disableAnvilEnchantRecipes` now default to `false`. Enabling
  either option still hides that entire recipe class and takes precedence over representative
  selection.
- **Optional recipe optimizations are selected against the installed class and method shapes.** A
  missing optional integration is skipped without a warning, while an installed but incompatible
  integration keeps its original recipe behavior and reports the incompatibility.

## 0.10.4

A startup interaction and display compatibility patch. Loading remains safe around third-party
screen extensions, and its progress panel now adapts to the available screen space.

### Fixed

- **Clicking JEED effect descriptions while JEI is still loading no longer crashes the client.**
  Mouse button events on container screens are held back until JEI publishes its runtime, preventing
  JEED and similar screen extensions from reading partially initialized JEI state. Normal input
  resumes immediately after startup completes. This broad 0.10.4 guard is replaced by the narrow
  JEED callback guard in 0.12.0.
- **The loading progress panel now remains fully visible across GUI scales and resolutions.** It
  evaluates the space to the right, left, below, and above the open container, chooses the widest
  fitting placement, and falls back to a screen-clamped position when no side can contain it. This
  includes 1920x1080 at high GUI scales and unusually wide modded containers.

## 0.10.3

A Just Enough Resources compatibility patch. JER plugin callbacks now preserve their client-thread
assumptions while JEI starts in the background.

### Fixed

- **Just Enough Resources registration no longer runs on the dedicated JEI startup thread.** JER's
  callbacks are executed synchronously on the client thread while preserving JEI's callback order,
  timing diagnostics, plugin context, and exception propagation. This has been verified with JER
  1.4.0.247 on Forge 1.20.1 and JER 1.6.0.17 on NeoForge 1.21.1.

## 0.10.2

A multiplayer startup rendering patch. JEI overlays now remain dormant until their runtime is
fully published when the client enters a server world.

### Fixed

- **Opening or rendering an inventory while joining a multiplayer server no longer lets JEI's
  bookmark overlay read an unpublished runtime.** JEI GUI initialization, layout updates, and
  overlay rendering now remain inactive while background startup is in progress, then resume on
  the first frame after runtime publication. This fixes `Jei Client Configs have not been created
  yet` crashes from `RecipeBookmarkElement` with JEI 19.27 and JEI++.

## 0.10.1

A startup interaction patch. Window events can no longer expose JEI's recipe GUI between runtime
callbacks and global runtime publication.

### Fixed

- **Resizing or maximizing the window while JEI is loading no longer lets a replayed click open a
  half-initialized recipe GUI.** Runtime-available callbacks and `Internal.setRuntime` now execute
  in one uninterrupted client-thread task, preserving JEI's callback-before-publication order
  without leaving an event-queue gap. Third-party `RecipesGui` open requests are also ignored
  while startup publication is incomplete. This fixes the FTB Quests + Ixeris crash reporting
  `Jei Client Configs have not been created yet` from `RecipeLayoutDrawableErrored`.

## 0.10.0

A loader identity and packaging consistency release. The mod id now matches the CurseForge slug,
and distribution filenames use that id directly instead of the Stonecutter loader/project suffix.

### Changed

- **The loader mod id is now `justenoughthreads`.** Metadata, JEI plugin UID, Mixin/refmap names,
  assets, translation keys, logger name, config filename, and release artifacts all use the
  CurseForge-aligned identity. Remove the old jar before installing this release so both loader
  identities are not loaded together.
- **Existing client configuration is preserved.** If `justenoughthreads-client.toml` is absent,
  the mod copies `jei_optimize-client.toml` to the new name before config registration. It never
  overwrites the new file or deletes the legacy file.
- **Release jars are now named from `mod.id`.** Forge and NeoForge artifacts use
  `justenoughthreads-<version>+<minecraft>.jar`. Loader identity remains available from the
  containing Stonecutter build directory and the jar's loader metadata.
- **The JEI loading progress panel is now right-aligned.** Its right edge follows the scaled
  screen's right margin instead of centering inside the empty area beside the inventory.

## 0.9.2

A profiler thread-safety patch. Background JEI startup no longer shares Minecraft's mutable
render-thread profiler state.

### Fixed

- **Background JEI startup is isolated from Minecraft's render-thread profiler.** Minecraft passes
  the mutable `ActiveProfiler.entries` map directly to `FilledProfileResults`, which iterates it
  without synchronization. Any startup callback that asks `Minecraft.getProfiler()` off-thread can
  race that iteration and cause a `ConcurrentModificationException`. The dedicated JEI startup
  thread now receives Minecraft's stateless `InactiveProfiler`; render-thread profiling remains
  unchanged. The reported run also showed a render-thread push/pop mismatch, so the crash report
  does not uniquely identify which mod wrote the shared profiler.

## 0.9.1

A startup-interaction safety patch. Opening an inventory while JEI is still indexing remains safe,
including in packs where another mod queues and replays GLFW input on the render thread.

### Fixed

- **Opening a container and pressing a key while JEI is loading no longer crashes the client.**
  JEI registers its screen input listeners before its runtime is published, so an early key or
  mouse event could call `Internal.getJeiRuntime()` and fail with `Jei Client Configs have not been
  created yet`. JEI-specific keyboard, character, click, release, scroll, and drag handlers now
  remain inactive until startup publication finishes; vanilla inventory input is not consumed.
  Verified against the exact JEI 15.21 input ABI and a real Forge screen-key event during active
  indexing. Ixeris can delay the event into this window, but does not duplicate it.

## 0.9.0

A large-list usability release. JEI now reports real ingredient-index chunk progress and publishes
its sidebar once when the completed index is ready, avoiding repeated partial refreshes in packs
with thousands of JEI pages.

### Added

- **A real chunk progress bar for background JEI loading.** The inventory-side loading panel shows
  an indeterminate preparation phase, followed by completed index chunks such as `12 / 47`, and a
  final publication phase. Progress advances only after a whole chunk has been indexed.

### Changed

- **The JEI sidebar is published once, after indexing reaches 100%.** Both worker-thread and
  client-tick filter builders now populate an isolated search index. Intermediate chunks no longer
  invalidate JEI's live sidebar cache; the client swaps the completed index and invalidates once,
  then runs runtime-available plugin callbacks before exposing the final runtime. This avoids a
  cache-refresh storm in packs with thousands of JEI pages.

## 0.8.1

A lifecycle correctness patch. Disconnecting while JEI is still building now stops its background
startup immediately instead of allowing it to continue after the world has closed.

### Fixed

- **JEI startup is cancelled when the client loses its server connection.** Network timeouts,
  server shutdowns, manual disconnects, and server transfers can bypass or delay JEI's own
  `JeiStarter.stop()` callback. Just Enough Threads now also cancels at Minecraft's client teardown
  boundary, invalidates the active generation, clears derived work, and prevents stale runtime
  publication. Verified through the real Forge 1.20.1 and NeoForge 1.21.1 disconnect paths while
  JEI was actively starting.

## 0.8.0

A responsiveness and correctness release. JEI startup can now run serially on a cancellable
background thread without making third-party plugin callbacks concurrent, and stale startup work
can no longer publish after leaving a world.

### Added

- **Responsive serial JEI startup.** JEI can build on one dedicated background thread while the
  render thread remains responsive. Plugin callbacks retain JEI's original order and are never
  dispatched concurrently. Runtime publication happens atomically on the client thread.
- **Immediate startup cancellation on world exit.** Each JEI start now has a generation token and
  a single-flight task. Leaving the world interrupts the active build, cancels derived work, and
  prevents an obsolete runtime from being published.
- **An in-game background loading indicator.** While JEI is starting asynchronously, container
  screens show a short status message in JEI's usual area to the right of the inventory. It
  disappears automatically when startup finishes or is cancelled.

### Fixed

- **Sophisticated Storage shulker box recipes now work with JEI 15.48.** Its special recipe wrapper
  did not have a JEI category extension, causing `minecraft:shulker_box_from_vanilla_shulker_box`
  and related recipes to be rejected as broken. Just Enough Threads now safely reuses the composed
  vanilla recipe's extension. Verified with JEI 15.48.0.179, Sophisticated Storage 1.4.79.2056,
  and Sophisticated Core 1.3.74.2216.
- **Runtime-available plugin callbacks now run on the client thread.** Moving this final callback
  batch off-thread caused JEI's own thread guard to reject runtime ingredient changes from Botania,
  CC: Tweaked, KubeJS, NuclearCraft, and Applied Energistics 2. JEI construction remains serial on
  the dedicated startup thread; `onRuntimeAvailable` callbacks and publication return to the client
  thread without changing plugin order.
- Removed PR #5's parallel plugin dispatch, main-thread retry, and incompatibility store. Parallel
  callbacks wrote JEI's shared registration containers concurrently, which could corrupt recipe
  maps, duplicate catalyst registrations, drop recipes, or hang startup.
- Removed the misleading parallel phase-barrier timer. JEI's normal serial phase timer and the
  optional per-plugin diagnostics now report the work that actually ran.
- Restored `parallelVanillaRecipes = false` and `stallWatchdog = true` as shipped defaults.

## 0.7.1

A diagnostics release. When JEI startup drags on, the log names JEI and whichever mod registered the
slow content, so the bug report lands on the wrong project. This release points at the code that is
actually spending the time, and gives you a way to keep playing until that code is fixed.

### Added

- **A stall watchdog that names the code responsible for a slow JEI startup.** Once a phase runs
  longer than `stallThresholdSeconds` (10 by default) the stack of the thread running it is sampled,
  and the frames it kept landing on are written to the log. It is purely observational: it never
  changes what runs, in what order, or on which thread. Turn it off with `stallWatchdog = false`.
- **`skipCreativeTabs`, an emergency hatch for a creative tab that will not finish building.** Listed
  tabs are left out of JEI's ingredient scan, by tab id (`examplemod:special_tab`) or by mod id
  (`examplemod`, which skips all of that mod's tabs). Their items no longer appear in JEI, so this is
  a way to keep playing while the real fix is made rather than a setting to leave on. An entry that
  matches nothing logs the list of tab ids that do exist.

### Fixed

- **The anvil recipe controls now work with JEI 15.48.** JEI moved its repair and enchanting recipe
  generators to no-argument instance methods; Just Enough Threads now selects a matching control
  variant instead of disabling both settings when it sees the new signatures.

### Changed

- **Generated anvil repair and enchanting recipes are now hidden by default.** Large packs can spend
  minutes generating every item and enchanted-book combination. Set either `disableAnvil...` option
  to `false` to restore that class of JEI recipes.
- **`parallelVanillaRecipes` now defaults to `false`.** Some modded recipes and lazy ingredient
  caches perform mutable or main-thread-only work when their ingredients are first resolved. The
  option remains available for controlled per-pack benchmarking.

## 0.7.0

A compatibility release. Just Enough Threads now adapts to the JEI build it finds instead of
assuming one particular shape, so a JEI update either keeps working or quietly steps aside.

### Added

- **Support for the reworked ingredient filter in newer JEI builds.** The off-thread search index
  has a second implementation that hooks JEI's own search factory instead of its constructor, and
  the matching one is chosen from what the installed JEI actually declares. Verified in game on JEI
  15.20.0.120 and 15.48.0.179 for 1.20.1, and on 19.27.0.340 for 1.21.1.

### Fixed

- **An unsupported JEI build no longer crashes the game.** Every patch is checked against the JEI
  that is actually installed, and any optimization whose target has changed shape is switched off
  with an explanation in the log instead of failing during startup. Reported for JEI 15.48.0.179 on
  1.20.1 and JEI 19.37.0.363 on 1.21.1.
  ([#1](https://github.com/Tonywww2/JEI-Optimize/issues/1))

### Changed

- The ingredient filter now reports the ingredient count next to the number of distinct ingredient
  uids. JEI keys its search index by uid, so the two differ whenever a pack contains ingredients
  that share one, and the old wording made that look like ingredients had been lost.

## 0.6.0

A correctness release. Two defects could make JEI drop recipes or serve data from a previous
world. Both are fixed, and the optimizations responsible were rebuilt on a design that keeps
their measured benefit without touching JEI from a worker thread.

### Fixed

- **Recipes could silently disappear from JEI.** `parallelVanillaRecipes` called JEI's
  `IRecipeCategory.isHandled` from worker threads. That call mutates a per-recipe extension
  cache inside JEI and invokes third-party category extensions, neither of which is thread
  safe, so concurrent access could corrupt the cache. Affected recipes were then dropped
  during registration, leaving `Failed to create recipe extension` errors in the log. Since
  JEI discards everything it classifies as unhandled, the loss could cover a large part of
  the recipe list. ([#2](https://github.com/Tonywww2/JEI-Optimize/issues/2))
- **A background index could leak into the next world.** The off-thread ingredient search
  build was not tied to a JEI runtime lifecycle. Leaving a world while a build was still
  running could publish that result into the JEI instance of the world you entered next.
  Builds now carry a runtime generation, are cancelled when JEI shuts down, and are
  discarded if they no longer belong to the current runtime.
- Client-tick work queued by the mod is now cleared when JEI shuts down, so nothing left
  over from a previous world runs against a new one.
- The client-tick queue no longer drops queued work when unrelated feature flags are
  disabled.

### Changed

- `parallelVanillaRecipes` now pre-resolves recipe ingredient tags on worker threads instead
  of running JEI's validation there. Workers read recipe data only and their results are
  discarded; JEI's own validation, ordering, and registration all run unchanged on the main
  thread after the workers have finished. Ingredient tag resolution is lazy and JEI triggers
  all of it during startup anyway, so doing it up front in parallel is where the saving comes
  from.
- `delayCompact` now runs JEI's recipe list compaction on the main thread on a later client
  tick instead of on a worker thread. Compaction trims the very lists JEI keeps serving
  queries from, so it was never safe off-thread. It still stays off the blocking startup
  path, which is what the option is for.

### Performance

Verified on Forge 1.20.1 and NeoForge 1.21.1 by entering the same world with the mod disabled
versus enabled. Building the ingredient search index remains the dominant win:

| Metric | Forge 1.20.1 | NeoForge 1.21.1 |
| --- | ---: | ---: |
| Building ingredient filter | 413 ms to 143 ms (-65%) | 528 ms to 258 ms (-51%) |
| Registering runtime | 705 ms to 579 ms (-18%) | 1016 ms to 734 ms (-28%) |
| Starting JEI (total) | 1918 ms to 1800 ms (-6%) | 2260 ms to 1913 ms (-15%) |

Measured on a small test pack. Savings scale with pack size, so larger packs see a much
bigger absolute reduction. Ingredient counts were identical with the mod on and off in every
run, and no recipes were lost.

`parallelVanillaRecipes` showed no measurable gain at this pack size: pre-resolving all
ingredients took under 15 ms and recipe registration time was unchanged within noise. Turn it
off if you prefer; the ingredient search index optimization is unaffected.

## 0.5.0

### Added

- JEI runtime state tracking, so background work can be tied to the active JEI runtime.

### Changed

- Vanilla recipe validation falls back to a sequential pass after a JEI runtime unload, to
  avoid a deadlock during in-world rebuilds.

## 0.4.0

### Added

- Compatibility with Advanced Loot Info: while it waits on the main thread for server data,
  the client now keeps processing its task queue instead of blocking outright.

### Changed

- `searchPreheat` now defaults to off. It builds a second, approximate search index that can
  override JEI's own results for prefixed queries, and it is redundant with
  `asyncIngredientFilter`, which rebuilds JEI's real search index off-thread.

## 0.3.0

### Fixed

- The off-thread ingredient filter build now reuses the filter's own `ElementPrefixParser`.
  Building with a fresh parser produced a search index whose prefixed storages (`@` mod,
  `$` tag, and so on) could never be matched by the filter's live queries, silently breaking
  prefixed search while plain text search kept working.

## 0.2.0

### Added

- First release of Just Enough Threads: off-thread JEI ingredient search index, parallel
  vanilla recipe validation, deferred recipe list compaction, and per-feature config toggles.

# JEI 异步优化 — Parallel Task Plan (multi-agent)

> Source: [design doc](jei-async-optimization-design.md) + [master task plan](task-plan.md).
> Rule: same-stage tasks do not share files and do not depend on each other; between stages may depend and are gated.

## 0. How agents use this

1. Claim a task whose prerequisite stages are all ☑ by setting ☐ to ◐ and signing owner.
2. Edit only files listed in Owns. Reads are read-only.
3. On completion update this plan, [task-plan.md](task-plan.md), and [jei-async-optimization-design.md](jei-async-optimization-design.md) if verification/design changed.
4. When a stage's tasks are all ☑, run its gate before unlocking the next stage.

Legend: ☐ todo · ◐ in-progress · ☑ done · ⛔ blocked.

## 1. Progress-update protocol

1. One owner per file in a stage. Never edit another task's Owns files.
2. Claim: change task marker from ☐ to ◐ and fill owner.
3. Completion: change ◐ to ☑, write output summary, tick mapped master task IDs.
4. Design writeback: update only resolved `to-verify` facts or real design changes.
5. Gate: when a stage is complete, run the stage check and record output in §5.
6. Change request: touching frozen conventions or another task's file requires a CR row in §7.

## 2. Shared conventions (FROZEN)

- Mod id: `justenoughthreads` (legacy id before 0.10.0: `jei_optimize`).
- Base package: `com.tonywww.jeioptimize`.
- Mixin package: `com.tonywww.jeioptimize.mixin`.
- Accessors package: `com.tonywww.jeioptimize.mixin.accessor`.
- Runtime package: `com.tonywww.jeioptimize.runtime`.
- Snapshot package: `com.tonywww.jeioptimize.snapshot`.
- Index package: `com.tonywww.jeioptimize.index`.
- Instrumentation package: `com.tonywww.jeioptimize.instrumentation`.
- Config package: `com.tonywww.jeioptimize.config`.
- Docs output root: `docs/tasks`.
- No local disk/cross-world cache. Caches are scoped to one JEI start lifecycle.
- Every feature has a config-file switch; `general.enabled=false` must disable all behavior changes.
- Worker threads may process only immutable snapshots and primitive/string/UID values.
- Worker-pool threads must not call `IModPlugin`, `IRecipeCategory`, `IIngredientHelper`,
  `IIngredientRenderer`, `Minecraft`, `Screen`, or mutable `ItemStack` logic. CR-1 permits only the
  single-flight `asyncStartup` thread to execute JEI's unchanged serial plugin loop.
- Every async publish must check generation on the client thread.

Frozen interface signatures:

```java
public enum AsyncIndexState { NOT_STARTED, SNAPSHOTTING, BUILDING, READY, FAILED }

public interface AsyncIndex<T> {
    AsyncIndexState state();
    CompletableFuture<T> future();
    Optional<T> readyValue();
    T awaitOrFallback(Supplier<T> fallback);
}
```

Frozen config keys:

- `general.enabled`
- `diagnostics.pluginTiming`
- `diagnostics.registrationCounts`
- `syncOptimizations.cacheScope`
- `syncOptimizations.batchIngredientFilterInit`
- `syncOptimizations.sortKeyCache`
- `syncOptimizations.delayCompact`
- `async.searchPreheat`
- `async.snapshotChunking`
- `async.sortPreheat`
- `async.recipeFocusPreheat`
- `async.catalystPreheat`
- `async.workerThreads`
- `async.snapshotBudgetMs`
- `async.asyncStartup`

## 3. Stages & dependency overview

```mermaid
flowchart LR
    A["Stage A\nResearch + contracts"] --> B["Stage B\nRuntime skeleton"]
    B --> C["Stage C\nDiagnostics"]
    B --> D["Stage D\nSync optimizations"]
    C --> E["Stage E\nAsync snapshots"]
    D --> E
    E --> F["Stage F\nAsync search/sort"]
    E --> G["Stage G\nRecipe/catalyst indexes"]
    F --> H["Stage H\nValidation"]
    G --> H
```

| Stage | Parallel tasks | Prereq | Milestone |
|---|---|---|---|
| A | PA-1, PA-2, PA-3 | — | M0 |
| B | PB-1, PB-2, PB-3, PB-4 | Gate A | M0 |
| C | PC-1, PC-2, PC-3 | Gate B | M1 |
| D | PD-1, PD-2, PD-3, PD-4 | Gate B | M2 |
| E | PE-1, PE-2, PE-3 | Gate C + Gate D | M3 |
| F | PF-1, PF-2, PF-3 | Gate E | M3 |
| G | PG-1, PG-2, PG-3 | Gate E | M4 |
| H | PH-1, PH-2, PH-3 | Gate F + Gate G | M5 |

## 4. Task details

### Stage A · Research + Contracts (prereq: none)

**PA-1 · Verify JEI targets** ☑ owner:agent1 output:`docs/tasks/jei-targets.md`
- Owns: `docs/tasks/jei-targets.md`
- Reads: `docs/jei-mixin-optimization-plan.md`, downloaded JEI dependency/source, `build.gradle.kts`
- Deliverable / Acceptance: JEI classes, methods, fields, and mixin target names for planned work are recorded as verified/to-verify.
- Maps to: T0.1

**PA-2 · Freeze contracts** ☑ owner:agent2 output:docs/tasks/contracts.md
- Owns: `docs/tasks/contracts.md`
- Reads: `docs/tasks/jei-async-optimization-design.md`, `docs/tasks/task-plan.md`
- Deliverable / Acceptance: Package layout, class names, async contracts, safety rules, and config keys are frozen.
- Maps to: T0.2, T0.3

**PA-3 · Validation scaffold doc** ☑ owner:agent3 output:created `docs/tasks/validation.md`
- Owns: `docs/tasks/validation.md`
- Reads: `docs/tasks/jei-async-optimization-design.md`, `gradle.properties`, `versions/1.20.1-forge/gradle.properties`
- Deliverable / Acceptance: Initial validation procedure includes Java 21 Gradle command, runClient smoke, and baseline evidence placeholders.
- Maps to: T2.3

Gate A: `docs/tasks/jei-targets.md`, `contracts.md`, and `validation.md` exist; no implementation begins until target risks are marked.

### Stage B · Runtime Skeleton (prereq: Gate A)

**PB-1 · Lifecycle state** ☑ owner:agent1 output:`src/main/java/com/tonywww/jeioptimize/runtime/JeiOptRuntimeState.java`
- Owns: `src/main/java/com/tonywww/jeioptimize/runtime/JeiOptRuntimeState.java`
- Reads: `docs/tasks/contracts.md`
- Deliverable / Acceptance: Generation begin/current/isCurrent/invalidate and cancellation hooks compile.
- Maps to: T1.1

**PB-2 · Executors** ☑ owner:agent2 output:src/main/java/com/tonywww/jeioptimize/runtime/JeiOptExecutors.java
- Owns: `src/main/java/com/tonywww/jeioptimize/runtime/JeiOptExecutors.java`
- Reads: `docs/tasks/contracts.md`, `JeiOptimize.java`
- Deliverable / Acceptance: Bounded worker executor and client-thread publish helper compile.
- Maps to: T1.2

**PB-3 · Async contracts + snapshots** ☑ owner:agent output:created contract/snapshot files; `compileJava` now passes
- Owns: `src/main/java/com/tonywww/jeioptimize/index/AsyncIndexState.java`, `src/main/java/com/tonywww/jeioptimize/index/AsyncIndex.java`, `src/main/java/com/tonywww/jeioptimize/snapshot/IngredientSearchSnapshot.java`, `src/main/java/com/tonywww/jeioptimize/snapshot/RecipeIndexSnapshot.java`
- Reads: `docs/tasks/contracts.md`
- Deliverable / Acceptance: Frozen async contracts and snapshot records compile.
- Maps to: T1.3

**PB-4 · Config system** ☑ owner:agent1 output:`JeiOptConfig.java`, `JeiOptFeatureFlags.java`, generated `run/config/justenoughthreads-client.toml`
- Owns: `src/main/java/com/tonywww/jeioptimize/config/JeiOptConfig.java`, `src/main/java/com/tonywww/jeioptimize/config/JeiOptFeatureFlags.java`, `src/main/java/com/tonywww/jeioptimize/JeiOptimize.java`
- Reads: `docs/tasks/contracts.md`, `src/main/resources/META-INF/mods.toml`
- Deliverable / Acceptance: Forge client config registers; every frozen config key exists; global and per-feature checks are readable by mixins.
- Maps to: T1.4

Gate B: `./gradlew.bat --no-daemon compileJava` with Java 21 Gradle runtime reaches Java compilation without contract errors.

### Stage C · Diagnostics (prereq: Gate B)

**PC-1 · Plugin timing** ☑ owner:agent1 output:`JeiOptDiagnostics.java`, `PluginCallerMixin.java`; diagnostics are config-gated and wired in mixin json
- Owns: `src/main/java/com/tonywww/jeioptimize/instrumentation/JeiOptDiagnostics.java`, `src/main/java/com/tonywww/jeioptimize/mixin/PluginCallerMixin.java`
- Reads: `docs/tasks/jei-targets.md`, runtime/config classes from Stage B
- Deliverable / Acceptance: Per plugin/stage timing logs are transparent and disabled by `diagnostics.pluginTiming=false`.
- Maps to: T2.1

**PC-2 · Registration counts** ☑ owner:agent2 output:JeiPluginCallContext + registration mixins compile and are wired; plugin context handoff still needs validation in timing path
- Owns: `src/main/java/com/tonywww/jeioptimize/instrumentation/JeiPluginCallContext.java`, `src/main/java/com/tonywww/jeioptimize/mixin/registration/**`
- Reads: `docs/tasks/jei-targets.md`, `JeiOptDiagnostics.java`
- Deliverable / Acceptance: Recipes/ingredients/aliases/categories/catalysts count attribution works by plugin UID and is disabled by `diagnostics.registrationCounts=false`.
- Maps to: T2.2

**PC-3 · Mixin config wiring** ☑ owner:agent output:`justenoughthreads.mixins.json` wires verified mixins; `compileJava` and `runClient` passed with no missing/invalid mixin errors
- Owns: `src/main/resources/justenoughthreads.mixins.json`
- Reads: PC-1 and PC-2 class names, `docs/tasks/contracts.md`
- Deliverable / Acceptance: Only verified diagnostic mixins are listed; runClient has no missing mixin class errors.
- Maps to: T1.4, T2.1, T2.2

Gate C: runClient reaches title screen or clean startup logs with diagnostics enabled; no JEI behavior changes expected.

### Stage D · Low-Risk Sync Optimizations (prereq: Gate B)

**PD-1 · Cache scope** ☑ owner:agent1 output:`src/main/java/com/tonywww/jeioptimize/runtime/JeiOptCacheScope.java`
- Owns: `src/main/java/com/tonywww/jeioptimize/runtime/JeiOptCacheScope.java`
- Reads: `JeiOptRuntimeState.java`, `JeiOptFeatureFlags.java`, `docs/tasks/contracts.md`
- Deliverable / Acceptance: One-start cache scope creates/clears with lifecycle and is bypassed by `syncOptimizations.cacheScope=false`.
- Maps to: T3.1

**PD-2 · IngredientFilter batch init** ☑ owner:agent2 output:IngredientFilterMixin + reserved accessor compile; mixin wired by PC3
- Owns: `src/main/java/com/tonywww/jeioptimize/mixin/IngredientFilterMixin.java`, `src/main/java/com/tonywww/jeioptimize/mixin/accessor/IngredientFilterAccessor.java`
- Reads: `docs/tasks/jei-targets.md`, `AsyncIndex` contracts, `JeiOptFeatureFlags.java`
- Deliverable / Acceptance: Batch add path preserves equivalence and is disabled by `syncOptimizations.batchIngredientFilterInit=false`.
- Maps to: T3.2

**PD-3 · Sort key cache** ☑ owner:agent output:`SortKey.java` + `IngredientSorterMixin.java`; wired by PC3; `runClient` passed
- Owns: `src/main/java/com/tonywww/jeioptimize/mixin/IngredientSorterMixin.java`, `src/main/java/com/tonywww/jeioptimize/index/SortKey.java`
- Reads: `JeiOptCacheScope.java`, `JeiOptFeatureFlags.java`, `docs/tasks/jei-targets.md`
- Deliverable / Acceptance: Sort order remains equivalent and is disabled by `syncOptimizations.sortKeyCache=false`.
- Maps to: T3.3

**PD-4 · Compact delay** ☑ owner:agent1 output:`src/main/java/com/tonywww/jeioptimize/mixin/RecipeManagerInternalCompactMixin.java`
- Owns: `src/main/java/com/tonywww/jeioptimize/mixin/RecipeManagerInternalCompactMixin.java`
- Reads: `JeiOptExecutors.java`, `JeiOptFeatureFlags.java`, `docs/tasks/jei-targets.md`
- Deliverable / Acceptance: Compact no longer blocks start path when enabled and is disabled by `syncOptimizations.delayCompact=false`.
- Maps to: T3.4

Gate D: compileJava succeeds; runClient smoke shows no changed JEI visible behavior.

### Stage E · Async Snapshot Foundation (prereq: Gate C + Gate D)

**PE-1 · Task registry** ☑ owner:agent1 output:`src/main/java/com/tonywww/jeioptimize/runtime/JeiOptTaskRegistry.java`
- Owns: `src/main/java/com/tonywww/jeioptimize/runtime/JeiOptTaskRegistry.java`
- Reads: `JeiOptRuntimeState.java`, `JeiOptExecutors.java`, `JeiOptFeatureFlags.java`, `AsyncIndex.java`
- Deliverable / Acceptance: Tasks register, cancel, and publish with generation checks; async scheduling respects feature gates.
- Maps to: T4.1

**PE-2 · Search snapshot builder** ☑ owner:agent2 output:src/main/java/com/tonywww/jeioptimize/snapshot/IngredientSearchSnapshotBuilder.java
- Owns: `src/main/java/com/tonywww/jeioptimize/snapshot/IngredientSearchSnapshotBuilder.java`
- Reads: `IngredientSearchSnapshot.java`, `JeiOptCacheScope.java`, `docs/tasks/jei-targets.md`
- Deliverable / Acceptance: Builds complete immutable search snapshots on client thread only.
- Maps to: T4.2

**PE-3 · Client tick queue** ☑ owner:agent output:`JeiOptClientTickQueue.java` + `ClientTickHookMixin.java`; wired by PC3; `compileJava` and `runClient` passed
- Owns: `src/main/java/com/tonywww/jeioptimize/runtime/JeiOptClientTickQueue.java`, `src/main/java/com/tonywww/jeioptimize/mixin/ClientTickHookMixin.java`
- Reads: `JeiOptTaskRegistry.java`, `docs/tasks/jei-targets.md`
- Deliverable / Acceptance: Snapshot work can be chunked by client tick budget.
- Maps to: T4.3

Gate E: compileJava succeeds; logs show async task registry and no stale publish after client close.

### Stage F · Async Search + Sort (prereq: Gate E)

**PF-1 · Async search index** ☑ owner:agent1 output:`AsyncSearchIndex.java`, `SearchIndexBuilder.java`; compileJava passed
- Owns: `src/main/java/com/tonywww/jeioptimize/index/AsyncSearchIndex.java`, `src/main/java/com/tonywww/jeioptimize/index/SearchIndexBuilder.java`
- Reads: `IngredientSearchSnapshotBuilder.java`, `AsyncIndex.java`, `JeiOptFeatureFlags.java`, `docs/tasks/jei-targets.md`
- Deliverable / Acceptance: Worker builds prefix indexes when `async.searchPreheat=true`; disabled path uses JEI baseline.
- Maps to: T5.1

**PF-2 · Search fallback mixin** ☑ owner:agent2 output:ElementSearchMixin + ElementSearchAccessor compile; mixin wired by PC3; async index attachment remains feature-path dependent
- Owns: `src/main/java/com/tonywww/jeioptimize/mixin/ElementSearchMixin.java`, `src/main/java/com/tonywww/jeioptimize/mixin/accessor/ElementSearchAccessor.java`
- Reads: `AsyncSearchIndex.java`, `docs/tasks/jei-targets.md`
- Deliverable / Acceptance: Early search waits/falls back without incomplete results.
- Maps to: T5.2

**PF-3 · Async sort index** ☑ owner:agent output:`AsyncSortIndex.java` + `AsyncIngredientSorterMixin.java`; wired by PC3; `compileJava` and `runClient` passed
- Owns: `src/main/java/com/tonywww/jeioptimize/index/AsyncSortIndex.java`, `src/main/java/com/tonywww/jeioptimize/mixin/AsyncIngredientSorterMixin.java`
- Reads: `SortKey.java`, `JeiOptTaskRegistry.java`, `JeiOptFeatureFlags.java`
- Deliverable / Acceptance: Worker computes ordering when `async.sortPreheat=true`; disabled path uses JEI baseline.
- Maps to: T5.3

Gate F: compileJava and runClient smoke pass with wired mixins; full search/sort equivalence matrix remains PH-1/PH-3 validation work.

### Stage G · Async Recipe + Catalyst Indexes (prereq: Gate E)

**PG-1 · Recipe snapshot builder** ☑ owner:agent1 output:`RecipeIndexSnapshotBuilder.java`, `RecipeManagerInternalAccessor.java`; direct JEI lib compileOnly dependency added; compileJava passed
- Owns: `src/main/java/com/tonywww/jeioptimize/snapshot/RecipeIndexSnapshotBuilder.java`, `src/main/java/com/tonywww/jeioptimize/mixin/accessor/RecipeManagerInternalAccessor.java`
- Reads: `RecipeIndexSnapshot.java`, `docs/tasks/jei-targets.md`
- Deliverable / Acceptance: Client thread extracts role UID sets; worker receives immutable snapshots only.
- Maps to: T6.1

**PG-2 · Recipe focus index** ☑ owner:agent2 output:AsyncRecipeFocusIndex + InternalRecipeManagerPluginMixin compile; mixin wired, async index attachment remains feature-path dependent
- Owns: `src/main/java/com/tonywww/jeioptimize/index/AsyncRecipeFocusIndex.java`, `src/main/java/com/tonywww/jeioptimize/mixin/InternalRecipeManagerPluginMixin.java`
- Reads: `RecipeIndexSnapshotBuilder.java`, `AsyncIndex.java`, `JeiOptFeatureFlags.java`
- Deliverable / Acceptance: R/U query results match baseline when `async.recipeFocusPreheat=true`; disabled path uses JEI baseline.
- Maps to: T6.2

**PG-3 · Catalyst index** ☑ owner:agent output:`AsyncCatalystIndex.java` + `RecipeMapCatalystMixin.java`; wired by PC3; `compileJava` and `runClient` passed
- Owns: `src/main/java/com/tonywww/jeioptimize/index/AsyncCatalystIndex.java`, `src/main/java/com/tonywww/jeioptimize/mixin/RecipeMapCatalystMixin.java`
- Reads: `RecipeIndexSnapshotBuilder.java`, `JeiOptFeatureFlags.java`, `docs/tasks/jei-targets.md`
- Deliverable / Acceptance: Catalyst lookup remains complete when `async.catalystPreheat=true`; disabled path uses JEI baseline.
- Maps to: T6.3

Gate G: compileJava and runClient smoke pass with wired mixins; full R/U and catalyst equivalence matrix remains PH-1/PH-3 validation work. Worker-side code uses snapshots/indexes rather than plugin/helper/category calls.

### Stage H · Validation + Writeback (prereq: Gate F + Gate G)

**PH-1 · Validation docs** ☑ owner:agent1 output:`docs/tasks/validation.md`; compileJava/runClient evidence recorded; manual equivalence matrices remain pending for feature-specific testing
- Owns: `docs/tasks/validation.md`
- Reads: implementation logs, `docs/tasks/task-plan.md`
- Deliverable / Acceptance: Manual checklists and runClient outcomes are recorded.
- Maps to: T7.1, T7.2

**PH-2 · Final docs writeback** ☑ owner:agent2 output:design/task/parallel docs synchronized with implementation state and remaining validation scope
- Owns: `docs/tasks/jei-async-optimization-design.md`, `docs/tasks/task-plan.md`, `docs/tasks/parallel-tasks.md`
- Reads: `docs/tasks/validation.md`, `docs/tasks/jei-targets.md`
- Deliverable / Acceptance: Resolved to-verify facts and changed decisions are propagated.
- Maps to: T7.3

**PH-3 · Release readiness check** ☑ owner:agent output:`docs/tasks/release-readiness.md`; build/smoke/mixin-load gates pass, release gate remains blocked on manual equivalence execution
- Owns: `docs/tasks/release-readiness.md`
- Reads: all docs, Gradle outputs, runClient logs
- Deliverable / Acceptance: Final gate summarizes what is safe, what is disabled, and remaining risks.
- Maps to: T7.1, T7.2, T7.3

Gate H: `runClient` smoke passes; equivalence checklist is filled; no unresolved H-level risk remains without explicit blocker note.

## 5. Research findings (fill-in)

| Finding | Status | Written by |
|---|---|---|
| JEI mixin target names | ☑ verified in `docs/tasks/jei-targets.md` | agent1 |
| Search storage external construction feasibility | ☑ resolved by `SearchIndexBuilder` / `AsyncSearchIndex` | agent1/agent2 |
| Recipe map replacement feasibility | ☑ resolved by `RecipeIndexSnapshotBuilder`, `AsyncRecipeFocusIndex`, `AsyncCatalystIndex` | agent1/agent2 |

## 6. File-ownership matrix

| File / dir | Owning task | Stage |
|---|---|---|
| `docs/tasks/jei-targets.md` | PA-1 | A |
| `docs/tasks/contracts.md` | PA-2 | A |
| `docs/tasks/validation.md` | PA-3, PH-1 ※ | A, H |
| `src/main/java/com/tonywww/jeioptimize/runtime/JeiOptRuntimeState.java` | PB-1 | B |
| `src/main/java/com/tonywww/jeioptimize/runtime/JeiOptExecutors.java` | PB-2 | B |
| `src/main/java/com/tonywww/jeioptimize/index/AsyncIndexState.java` | PB-3 | B |
| `src/main/java/com/tonywww/jeioptimize/index/AsyncIndex.java` | PB-3 | B |
| `src/main/java/com/tonywww/jeioptimize/snapshot/IngredientSearchSnapshot.java` | PB-3 | B |
| `src/main/java/com/tonywww/jeioptimize/snapshot/RecipeIndexSnapshot.java` | PB-3 | B |
| `src/main/java/com/tonywww/jeioptimize/config/JeiOptConfig.java` | PB-4 | B |
| `src/main/java/com/tonywww/jeioptimize/config/JeiOptFeatureFlags.java` | PB-4 | B |
| `src/main/java/com/tonywww/jeioptimize/JeiOptimize.java` | PB-4 | B |
| `src/main/java/com/tonywww/jeioptimize/instrumentation/JeiOptDiagnostics.java` | PC-1 | C |
| `src/main/java/com/tonywww/jeioptimize/mixin/PluginCallerMixin.java` | PC-1 | C |
| `src/main/java/com/tonywww/jeioptimize/mixin/JeiStarterMixin.java` | CR-1 | H |
| `src/main/java/com/tonywww/jeioptimize/mixin/JeiStarterPublishLegacyMixin.java` | CR-1 | H |
| `src/main/java/com/tonywww/jeioptimize/mixin/JeiStarterPublishModernMixin.java` | CR-1 | H |
| `src/main/java/com/tonywww/jeioptimize/instrumentation/JeiPluginCallContext.java` | PC-2 | C |
| `src/main/java/com/tonywww/jeioptimize/mixin/registration/**` | PC-2 | C |
| `src/main/resources/justenoughthreads.mixins.json` | PC-3 | C |
| `src/main/java/com/tonywww/jeioptimize/runtime/JeiOptCacheScope.java` | PD-1 | D |
| `src/main/java/com/tonywww/jeioptimize/mixin/IngredientFilterMixin.java` | PD-2 | D |
| `src/main/java/com/tonywww/jeioptimize/mixin/accessor/IngredientFilterAccessor.java` | PD-2 | D |
| `src/main/java/com/tonywww/jeioptimize/mixin/IngredientSorterMixin.java` | PD-3 | D |
| `src/main/java/com/tonywww/jeioptimize/index/SortKey.java` | PD-3 | D |
| `src/main/java/com/tonywww/jeioptimize/mixin/RecipeManagerInternalCompactMixin.java` | PD-4 | D |
| `src/main/java/com/tonywww/jeioptimize/runtime/JeiOptTaskRegistry.java` | PE-1 | E |
| `src/main/java/com/tonywww/jeioptimize/snapshot/IngredientSearchSnapshotBuilder.java` | PE-2 | E |
| `src/main/java/com/tonywww/jeioptimize/runtime/JeiOptClientTickQueue.java` | PE-3 | E |
| `src/main/java/com/tonywww/jeioptimize/mixin/ClientTickHookMixin.java` | PE-3 | E |
| `src/main/java/com/tonywww/jeioptimize/index/AsyncSearchIndex.java` | PF-1 | F |
| `src/main/java/com/tonywww/jeioptimize/index/SearchIndexBuilder.java` | PF-1 | F |
| `src/main/java/com/tonywww/jeioptimize/mixin/ElementSearchMixin.java` | PF-2 | F |
| `src/main/java/com/tonywww/jeioptimize/mixin/accessor/ElementSearchAccessor.java` | PF-2 | F |
| `src/main/java/com/tonywww/jeioptimize/index/AsyncSortIndex.java` | PF-3 | F |
| `src/main/java/com/tonywww/jeioptimize/mixin/AsyncIngredientSorterMixin.java` | PF-3 | F |
| `src/main/java/com/tonywww/jeioptimize/snapshot/RecipeIndexSnapshotBuilder.java` | PG-1 | G |
| `src/main/java/com/tonywww/jeioptimize/mixin/accessor/RecipeManagerInternalAccessor.java` | PG-1 | G |
| `src/main/java/com/tonywww/jeioptimize/index/AsyncRecipeFocusIndex.java` | PG-2 | G |
| `src/main/java/com/tonywww/jeioptimize/mixin/InternalRecipeManagerPluginMixin.java` | PG-2 | G |
| `src/main/java/com/tonywww/jeioptimize/index/AsyncCatalystIndex.java` | PG-3 | G |
| `src/main/java/com/tonywww/jeioptimize/mixin/RecipeMapCatalystMixin.java` | PG-3 | G |
| `docs/tasks/jei-async-optimization-design.md` | PH-2 ※ | H |
| `docs/tasks/task-plan.md` | PH-2 ※ | H |
| `docs/tasks/parallel-tasks.md` | PH-2 ※ | H |
| `docs/tasks/release-readiness.md` | PH-3 | H |

※ Cross-stage relay files; serial handoff only, never same-stage sharing.

## 7. Change log (CR)

| # | date | by | change (convention / borrowed file) | resolution |
|---|---|---|---|---|
| CR-1 | 2026-08-07 | GitHub Copilot | Add `async.asyncStartup`; permit one dedicated startup thread to execute JEI and plugin callbacks serially; update validated defaults. | User approved. Plugin parallel dispatch was removed; startup is single-flight, stop-cancellable, generation-scoped, and publishes runtime atomically on the client thread. |
| CR-2 | 2026-09-17 | GitHub Copilot | Implement tooltip design Phase 0 with `diagnostics.tooltipSearchMetrics=false` and independent `TooltipSearchSnapshot`; no cache lifetime or worker safety relaxation. | User requested implementation of the design. Shadow diagnostics retain native search; suppression, persistent caching and a default-on worker search are not approved by this change. |
| CR-3 | 2026-09-17 | GitHub Copilot | Continue tooltip implementation through acceptance: `async.tooltipSearchIndex=false`, `syncOptimizations.tooltipStringCache=true`; client-tick extraction, ordinal-only worker suffix storage, GUI-registration completion gate and atomic client publication. | User requested continued implementation through acceptance. Cache is bounded and build-local (no cross-build UID reuse); live reload retains native synchronous rebuild. Public MethodHandles bridge the verified JEI internal package changes; unknown storage bypasses optimization. No default-on release or disk cache. |
| CR-4 | 2026-09-17 | GitHub Copilot | Implement measured tooltip batch pipeline: two waiting batches, byte backpressure, one writer with explicit stop acknowledgement; separate getter/add/build-step/client-tick/runtime timing; verify JEI15.59.0.212 and19.56.0.441 tooltip paths. | User requested implementation. Shared tick fairness, client-only callbacks, build-local cache and default-off flag remain unchanged. Allocation/recipe patches require new large-pack evidence; runtime publication is not a sidebar-interaction measurement. |
| CR-5 | 2026-09-17 | GitHub Copilot | Remediate measured ATM9 startup stalls: coalesce verified JEI grid layout callbacks during unpublished runtime delivery; route Blue Skies/Delightful to client; connect native budgeted builds to the existing GUI completion gate; correct cross-window frame metrics. | User requested plan and fixes. Only grid layout notifications are delayed; ingredient mutation, cache invalidation, third-party listeners and explicit queries stay synchronous. Flush before runtime publication; discard queued layouts on failure/stale generation. No callback parallelism or exception suppression. Existing async startup/filter switches retain control; third-party ABI/recipe failures remain separate acceptance blockers. |
| CR-6 | 2026-09-17 | GitHub Copilot | Separate MineColonies core caching from optional Tweaks ABI; make Iron's Spells compaction an atomic maker/recipe feature with exact descriptors and complete reflective dependencies. | User requested continued repairs. Existing defaults, thread routing and cache lifetimes unchanged. ATM9 MineColonies core JAR accepted without Tweaks; unsupported Iron's Spells3.4.0.11 stays native,3.16.3 Forge/NeoForge contracts accepted. No new performance claim or live instance deployment. |
| CR-7 | 2026-09-17 | GitHub Copilot | Add `syncOptimizations.fixMineColoniesAttributeModifiers=true` for verified Forge MineColonies JEI attribute calculations. Wrap the temporary instance's modifier consumer with vanilla equipment remove-then-add behavior. | User requested fixing MineColonies exceptions. Preserve original collection order, getter count, base value, operations, clamping and unrelated exception handling. Scope requires MineColonies JEI recipe registration; no player/citizen state changes or global attribute patch. A UUID pre-deduplication prototype failed mixed-operation numerical tests and was replaced, not shipped. |
| CR-8 | 2026-09-20 | GitHub Copilot | Guard pre-render bookmark layout against missing runtime; move coalesced layout flush after runtime installation. | User requested fixing the0.14.0/JEI15.59 inventory crash. Supersedes CR-5 flush ordering: callbacks remain serial, then runtime installation, then grid refresh on the same client task. Nullable runtime accessor is field-ABI gated across five JEI releases; no bookmark deletion, main-thread waits, or early partial-index publication. |
| CR-9 | 2026-12-30 | Codex | FI P0–P2 and P0 stability fixes requested by the user. Move ID and logger to core.ModInfo, revision to runtime.ResourceRevision, appender to index.ElementAppender, startup callbacks to their owning task, and startup diagnostics out of the driver. | Keep the existing entry point, public delegates, Mixin package, configuration keys and CR-8 order. Gate asynchronous delivery as one ABI group. Cover migration, missing targets, concurrent filters, cancellation, reload and cleanup in the existing tooltip tests. |
| CR-10 | 2026-12-30 | Codex | Strict FI layout and R1–R5 checks requested by the user. Split loader entry and configuration from the common facade. Move runtime, diagnostics, search, publication, recipes and integrations into their respective core, content, compat, dev and platform packages. See [the class map](../fi-package-map.tsv). | Keep the root ID/logger facade, config schema and filenames, JEI UID, mixin handlers and client order, startup and publication contracts. Migrate internal package names, manifest bindings, tooling and tests together. Limit JEI injection to the physical client. Check all three nodes and one client smoke run. No scheduling, cache or performance changes. |
| CR-11 | 2026-12-30 | Codex | Performance P0–P2 requested by the user. Add opt-in startup and search measurements, adjust budgeted storage work, isolate Celestial input enumeration and cache publication. Follow sampled hotspots in MezzConfig path normalization, MineColonies job tool slots and Sophisticated Storage catalog creation. | Preserve FI direction, client-owned JEI objects, generation and reload checks, cancellation, original plugin order and query semantics. Compare isolated snapshots with the same instrumentation. See [measurements and limitations](../performance-p0-p2-0.15.0.md). |
| CR-12 | 2026-12-30 | Codex | Investigate Forge 1.20.1 and ATM11 performance regressions. Check stock MezzConfig formatting and the Placebo component hash loop. | Keep tick limits, JEI and third-party callbacks, order and component invalidation. Scope shortcuts to the client extraction batch. Compare the same binary with opt-outs. |
| CR-13 | 2026-12-30 | Codex | Share JEI recipe postings and adapt client work to recent costs, outstanding owners and writer pressure. Compare isolated Forge, SDBF, ATM11 and ATM9 fixtures. | Preserve native UID extraction, per-role query semantics, single-writer order and tick budget. Unknown ABIs keep the native map. [Measurements](../shared-index-scheduling-0.15.0.md) and [design review](../jei-derived-data-design.md). |

## 8. Parallel task ↔ milestone ↔ master plan

| Parallel task | Master-plan IDs | Milestone |
|---|---|---|
| PA-1 | T0.1 | M0 |
| PA-2 | T0.2, T0.3 | M0 |
| PA-3 | T2.3 | M1 |
| PB-1 | T1.1 | M0 |
| PB-2 | T1.2 | M0 |
| PB-3 | T1.3 | M0 |
| PB-4 | T1.4 | M0 |
| PC-1 | T2.1 | M1 |
| PC-2 | T2.2 | M1 |
| PC-3 | T1.4, T2.1, T2.2 | M1 |
| PD-1 | T3.1 | M2 |
| PD-2 | T3.2 | M2 |
| PD-3 | T3.3 | M2 |
| PD-4 | T3.4 | M2 |
| PE-1 | T4.1 | M3 |
| PE-2 | T4.2 | M3 |
| PE-3 | T4.3 | M3 |
| PF-1 | T5.1 | M3 |
| PF-2 | T5.2 | M3 |
| PF-3 | T5.3 | M3 |
| PG-1 | T6.1 | M4 |
| PG-2 | T6.2 | M4 |
| PG-3 | T6.3 | M4 |
| PH-1 | T7.1, T7.2 | M5 |
| PH-2 | T7.3 | M5 |
| PH-3 | T7.1, T7.2, T7.3 | M5 |
# Handoff: Chloride JEI overlay Mixin fails on JEI 15.67+

Status: analysis complete, no fix started. Written 2026-10-30 for the next agent.

## 1. Problem

On Minecraft 1.20.1 Forge, JEI never finishes starting when Chloride `1.8.1` is installed with
JEI `15.74.0.228` or `15.74.0.232`. The game keeps running, but the JEI sidebar never appears.

The failure is in Chloride, not in Just Enough Threads (JET). JET only appears in the stack because
it runs JEI's GUI registration step on the client thread.

## 2. Evidence

Source: two `debug.log` files from the `SenDimsBanForges` Prism instance, 2026-10-30 16:21 and
16:27 local time. Both runs: Forge 1.20.1, Java 21.0.5, JET `0.14.6+1.20.1`,
`chloride-FORGE-mc1.20.1-v1.8.1.jar`. The first run used JEI `15.74.0.232`, the second `15.74.0.228`.
Both fail identically.

Failure chain (abridged):

```text
[Render thread/FATAL] [mixin/]: Mixin apply for mod (unknown) failed
  chloride.mixin.json:jei_rei_emi.JeiOverlayMixin -> mezz.jei.gui.overlay.IngredientListOverlay:
  InvalidMixinException @Shadow field configButton was not located in the target class
  mezz.jei.gui.overlay.IngredientListOverlay. Using refmap chloride.mixin-refmap.json
    at mezz.jei.gui.startup.OverlayHelper.createIngredientListOverlay(OverlayHelper.java:132)
    at mezz.jei.gui.startup.JeiGuiStarter.start(JeiGuiStarter.java:164)
    at mezz.jei.forge.plugins.forge.ForgeGuiPlugin.registerRuntime(ForgeGuiPlugin.java:53)
    ...
    at com.tonywww.jeioptimize.runtime.JeiOptFilterBootstrap.runGuiRegistration(...)
    at com.tonywww.jeioptimize.runtime.JeiOptExecutors.lambda$runOnMainThreadAndWait$3(...)
[justenoughthreads-start/ERROR] [com.tonywww.jeioptimize.JeiOptimize/]:
  JEI failed to start on the background thread
  MixinTransformerError -> MixinApplyError -> InvalidMixinException (same message)
[Render thread/ERROR] [BlockableEventLoop/FATAL]: Error executing task on Client
  java.lang.RuntimeException: JEI failed to start
```

The failure happens immediately after `Building ingredient filter took ...` (24,082 ingredients),
when JEI first loads `IngredientListOverlay`.

## 3. Root cause

`@Shadow` fields must match both name and type. JEI changed the type of
`IngredientListOverlay.configButton` and removed the old class:

| JEI build | `configButton` type | Source |
|---|---|---|
| 15.21.0.148 | `mezz.jei.gui.elements.GuiIconToggleButton` | class file in local JAR |
| 15.62.0.219 | `mezz.jei.gui.elements.GuiIconToggleButton` | class file in local JAR |
| 15.74.0.232 | `mezz.jei.gui.elements.IconButton` (plus a new `ConfigButtonController configButtonController`) | class file in local JAR |

Upstream change: JEI commit `9c1a8195` ("Merge lookup history into ingredient or bookmark lists with
backgrounds", 2026-10-15) on the `1.20.1` branch, during specification version `15.67.0`.
`GuiIconToggleButton.java` no longer exists on that branch. Expect every JEI build from `15.67.0`
onward to break this Chloride Mixin. Builds up to `15.66.x` should still work but were not tested.

Local JARs used for the table (under the JET repo):

- `build/compat-jei-15.74-2026-10-30/jars/jei-1.20.1-forge-15.21.0.148.jar`
- `build/pr-review-2026-10-21/jars/jei-1.20.1-forge-15.62.0.219.jar`
- `build/compat-jei-15.74-2026-10-30/jars/jei-1.20.1-forge-15.74.0.232.jar`

Because the Mixin failure is critical, `IngredientListOverlay` cannot be defined at all. Every later
attempt to load it fails the same way, so JEI cannot recover in that session.

## 4. Why JET is not the cause

`JeiGuiStarter.start` loads `IngredientListOverlay` in JEI's own startup. Without JET the same class
load happens on the render thread and hits the same Mixin failure. JET's `runGuiRegistration` only
changes which thread performs it.

This is reasoned from the stack, not yet confirmed by a run. Confirm it in step 5.1.

## 5. Work for the next agent

### 5.1 Confirm and inspect

1. Reproduce with JET disabled (`general.enabled = false` in
   `config/justenoughthreads-client.toml`) or removed. Expect the same `InvalidMixinException`.
2. Inspect the Chloride JAR from the instance `mods` folder
   (`C:\Users\Tony\AppData\Roaming\PrismLauncher\instances\SenDimsBanForges\minecraft\mods\chloride-FORGE-mc1.20.1-v1.8.1.jar`).
   Access to this folder was not granted in the session that wrote this note; ask the user first.
   Find out:
   - which mixins `chloride.mixin.json` lists under `jei_rei_emi`, and whether it has a Mixin
     config plugin that gates them;
   - what `JeiOverlayMixin` does with `configButton` (draw, hide, reposition, input);
   - whether a Chloride config option (its changelogs mention a "JREMI" option) disables these
     mixins before they are applied, or only disables behavior at runtime. Only the first helps.
3. Check for a newer Chloride release that supports JEI 15.67+, and for an existing upstream issue.

### 5.2 Options

| Option | Effect | Notes |
|---|---|---|
| A. Update Chloride | Fixes the root cause | Only if upstream has released a fix |
| B. Disable Chloride's JEI integration by config | JEI starts; Chloride's JEI overlay tweak is lost | Works only if the option prevents Mixin application (see 5.1) |
| C. Pin JEI to 15.66.x or earlier | JEI starts with Chloride intact | Loses JEI 15.67+ fixes and Lucene search; verify the exact last good build |
| D. Report upstream | Lets Chloride fix it properly | Include the table in section 3 and the stack in section 2 |
| E. JET startup diagnostic | Clear log line when Chloride and JEI 15.67+ are both present | Does not fix anything; low cost |
| F. JET cancels Chloride's Mixin (for example with MixinSquared) | JEI starts | Adds a dependency and patches another mod's code; not recommended without user approval |

Recommended: confirm with 5.1, then D plus whichever of A, B or C works for the user. E is optional.
Do not start F without explicit approval.

### 5.3 If JET code changes (option E only)

- Detect by the presence of `chloride.mixin.json` or the `chloride` mod ID together with JEI
  `IngredientListOverlay` lacking a `GuiIconToggleButton configButton` field. Do not hard-code
  Chloride version numbers as the only check.
- The warning must not change behavior and must not run on the render thread's hot path.
- Add a regression check next to the existing ABI tests (`src/test/java/com/tonywww/jeioptimize/Tooltip*AbiTest.java`).
- The user's CHANGELOG rule: describe only JET's own change; do not name other mods.

## 6. Acceptance

- The cause is confirmed by a run with JET disabled, or the note is corrected if JET turns out to
  be involved.
- The user has a working combination (Chloride update, config change, or JEI pin) verified in the
  `SenDimsBanForges` instance: JEI publishes its runtime and the sidebar appears.
- Any JET change builds on all three targets and passes the regression suites.

## 7. Unrelated items in the same logs

These were seen in the same runs and are not part of this handoff:

- JET fuel compaction failed on JEI `15.74.0.232` with `IncompatibleClassChangeError`
  (argument slot reuse in R8-optimized JEI). Being fixed separately.
- `sgjourney:jei_plugin` called `removeIngredientsAtRuntime` from the JET startup thread. Being
  fixed separately.
- Apotheosis `socketing` smithing recipe throws `IndexOutOfBoundsException` in its own `assemble`.
- KubeJS script `astral_gem_stacking_jei.js` line 54 calls a missing `console.info`.

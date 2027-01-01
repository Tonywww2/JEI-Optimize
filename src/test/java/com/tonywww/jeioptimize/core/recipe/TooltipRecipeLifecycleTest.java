package com.tonywww.jeioptimize.core.recipe;

import com.tonywww.jeioptimize.compat.celestialforge.CelestialForgeReinforceCache;
import com.tonywww.jeioptimize.compat.gtceu.GtceuRecipeRegistrationBatcher;
import com.tonywww.jeioptimize.core.diagnostics.JeiRuntimeGeneration;
import com.tonywww.jeioptimize.core.recipe.client.BrewingRecipeIndex;
import com.tonywww.jeioptimize.core.recipe.client.SharedRecipeIndex;
import com.tonywww.jeioptimize.core.recipe.client.TooltipSharedRecipeIndexTest;
import com.tonywww.jeioptimize.core.runtime.JeiOptRuntimeState;
import com.tonywww.jeioptimize.core.runtime.ResourceRevision;
import com.tonywww.jeioptimize.core.runtime.client.JeiOptClientTickQueue;
import com.tonywww.jeioptimize.platform.compat.create.CreateRecipeExclusions;
import com.tonywww.jeioptimize.platform.jei.client.JeiOptStartupDriver;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public final class TooltipRecipeLifecycleTest {
    public static void main(String[] arguments) throws Exception {
        verifyVersionClassification();
        verifyMenuScopes();
        verifyRepresentatives();
        verifyFuelKeys();
        verifyPairCoverage();
        verifyRegistrationBatches();
        verifyCreateExclusionIndex();
        TooltipRecipeCandidatesTest.verify();
        com.tonywww.jeioptimize.platform.recipe.client.TooltipCategoryProjectionTest.verify();
        com.tonywww.jeioptimize.core.snapshot.TooltipCandidateDirectoryTest.main(new String[0]);
        com.tonywww.jeioptimize.platform.compat.nuclearcraft.TooltipIsotopeNamesTest.main(new String[0]);
        com.tonywww.jeioptimize.core.index.TooltipSearchFragmentsTest.main(new String[0]);
        verifyIndex();
        verifySharedPostings();
        TooltipSharedRecipeIndexTest.verify();
        verifyReinforceScope();
        verifyTeardown();
        verifyReentrantTeardown();
        System.out.println("TooltipRecipeLifecycleTest passed");
    }

    private static void verifySharedPostings() {
        var index = new SharedRecipeIndex<String>();
        String first = new String("one");
        String equal = new String("one");
        List<String> missing = index.get(null, "b");
        index.addLegacy(first, List.of("a", "b", "c"));
        List<String> live = index.get(null, "b");
        index.addLegacy("two", List.of("a", "b", "c"));
        index.addLegacy("three", List.of("a"));
        check(live.equals(List.of(first, "two")) && missing.isEmpty(), "a shared suffix is invisible to other UIDs");
        index.addLegacy(equal, List.of("b", "c"));
        index.compact();
        index.addLegacy("four", List.of("a", "b", "b"));
        check(index.get(null, "a").equals(List.of(first, "two", "three", "four")), "original sequence");
        check(live.size() == 5 && live.get(2) == equal && live.get(3) == live.get(4), "fork, identity and duplicates");
        check(index.get(null, "c").size() == 3, "compact preserves independent lengths");
        try {
            live.clear();
            throw new AssertionError("modifiable lookup");
        } catch (UnsupportedOperationException expected) {
            // JEI exposes single-list results as unmodifiable live views.
        }

        var typed = new SharedRecipeIndex<String>();
        typed.addExact(first, "item", "x");
        typed.addExact("liquid", "fluid", "x");
        typed.addGrouping(equal, "item", "g");
        typed.addGrouping("group", "item", "g");
        var merged = typed.get("item", "x", "g");
        typed.addExact("later", "item", "x");
        check(merged.equals(List.of("one", "group")) && merged.get(0) == first, "exact-first distinct snapshot");
        check(typed.get("fluid", "x").equals(List.of("liquid")), "UID type isolation");
        check(typed.get("item", "g", "g").get(0) == equal, "same key, group only");
        typed.addExact("same", "item", "g");
        check(typed.get("item", "g", "g").equals(List.of("same", "one", "group")), "same-key merge");
    }

    private static void verifyReinforceScope() {
        long generation = JeiOptRuntimeState.currentGeneration();
        var scope = CelestialForgeReinforceCache.capture(generation);
        check(scope != null && scope == CelestialForgeReinforceCache.capture(generation), "reuse current recipe scope");
        Object recipe = new Object() {
            @Override public int hashCode() { throw new AssertionError("called a mod's hashCode"); }
        };
        check(scope.getResult(recipe) == null, "weak keys use recipe identity");
        ResourceRevision.advance();
        var fresh = CelestialForgeReinforceCache.capture(generation);
        check(fresh != scope && fresh != null, "reload detaches the old pool");
        CelestialForgeReinforceCache.clear();
        check(CelestialForgeReinforceCache.capture(generation) != fresh, "clear replaces the scope within a generation");
        check(CelestialForgeReinforceCache.capture(generation - 1) == null, "refuse a cancelled startup");
        CelestialForgeReinforceCache.clear();
    }

    private static void verifyVersionClassification() {
        check(JeiRuntimeGeneration.classify("15.74.0.228+202612120000") == JeiRuntimeGeneration.JEI_15_MODERN,
            "large build metadata must not break startup");
        check(JeiRuntimeGeneration.classify("15.20.0.113-rc.2") == JeiRuntimeGeneration.JEI_15_LEGACY,
            "pre-release suffix");
        check(JeiRuntimeGeneration.classify("29.43.0.100") == JeiRuntimeGeneration.JEI_19_PLUS, "new JEI");
        for (String version : List.of("", "?", "15..48", "15.20.0.111", "19.2147483648", "a.b.c")) {
            check(JeiRuntimeGeneration.classify(version) == JeiRuntimeGeneration.UNKNOWN, "unrecognized " + version);
        }
    }

    private static void verifyMenuScopes() throws Exception {
        Object first = new String("menu");
        Object different = new String("menu");
        var outer = MenuUpdateSuppressor.suppress(first);
        check(!MenuUpdateSuppressor.isSuppressed(different), "suppression uses identity");
        var middle = MenuUpdateSuppressor.suppress(different);
        var inner = MenuUpdateSuppressor.suppress(first);
        outer.close();
        outer.close();
        check(MenuUpdateSuppressor.isSuppressed(first), "nested scope survives out-of-order close");
        check(!CompletableFuture.supplyAsync(() -> MenuUpdateSuppressor.isSuppressed(first)).get(),
            "another thread is never suppressed");
        middle.close();
        check(!MenuUpdateSuppressor.isSuppressed(different), "out-of-order removal");
        inner.close();
        check(!MenuUpdateSuppressor.isSuppressed(first), "last guard releases the menu");
        try (var ignored = MenuUpdateSuppressor.suppress(first)) {
            throw new IllegalStateException("failed recipe simulation");
        } catch (IllegalStateException expected) {
            check(!MenuUpdateSuppressor.isSuppressed(first), "exception closes the guard");
        }
        MenuUpdateSuppressor.suppress(null).close();
        check(!MenuUpdateSuppressor.isSuppressed(null), "no null suppression");
    }

    private static void verifyRepresentatives() {
        var inputs = List.of("a:steel_sword", "a:steel_sword", "b:gold_sword", "b:gold_pickaxe", "c:iron_axe");
        var outputs = List.of(11, 12, 13, 14, 15);
        var pairs = ParallelRepresentativeSelector.selectParallelFamilies(inputs, outputs, key -> key, 2, true);
        check(pairs.inputs().equals(List.of(inputs.get(0), inputs.get(3)))
            && pairs.outputs().equals(List.of(11, 14)), "first representative and paired output retained");
        var unknown = ParallelRepresentativeSelector.selectFamilies(inputs, key -> key.startsWith("c") ? null : key, 1);
        check(unknown.equals(List.of(inputs.get(0), inputs.get(4))), "generic unknown keys pass through after quota");
        check(ParallelRepresentativeSelector.selectParallelExamples(List.of(), List.of(), 1).inputs().isEmpty(),
            "empty paired input");
        try {
            ParallelRepresentativeSelector.selectParallelFamilies(inputs, List.of(1), key -> key, 1, true);
            throw new AssertionError("misaligned output list");
        } catch (IllegalArgumentException expected) {
            // Reject mismatched inputs before truncation.
        }
        List<Integer> many = java.util.stream.IntStream.range(0, 50_000).boxed().toList();
        int[] reads = {0};
        var selected = ParallelRepresentativeSelector.selectParallelFamilies(many, many, item -> {
            reads[0]++;
            return "test:tool_" + item;
        }, 16, true);
        check(reads[0] == 16 && selected.inputs().equals(many.subList(0, 16))
            && selected.outputs().equals(selected.inputs()), "stop after the last required item key");
    }

    private static void verifyFuelKeys() {
        Object item = new Object();
        Object uid = "same JEI uid";
        var first = new FuelRecipeCompactor.FuelInput(uid, item, 1, Map.of("variant", 3));
        var duplicate = new FuelRecipeCompactor.FuelInput(uid, item, 1, Map.of("variant", 3));
        var differentCount = new FuelRecipeCompactor.FuelInput(uid, item, 2, Map.of("variant", 3));
        var differentData = new FuelRecipeCompactor.FuelInput(uid, item, 1, Map.of("variant", 4));
        var otherItem = new FuelRecipeCompactor.FuelInput(uid, new Object(), 1, Map.of("variant", 3));
        check(first.equals(duplicate) && !first.equals(differentCount) && !first.equals(differentData)
            && !first.equals(otherItem), "fuel grouping preserves count, item and components");
    }

    private static void verifyPairCoverage() {
        check(CoveragePairPlanner.plan(0, 3).isEmpty() && CoveragePairPlanner.plan(4, 0).isEmpty(),
            "there is no valid combination when one side is empty");
        for (int items = 1; items <= 12; items++) {
            for (int variants = 1; variants <= 12; variants++) {
                var pairs = CoveragePairPlanner.plan(items, variants);
                check(pairs.size() == Math.max(items, variants), "compact one-dimensional coverage");
                check(pairs.stream().map(CoveragePairPlanner.Pair::itemIndex).distinct().count() == items
                    && pairs.stream().map(CoveragePairPlanner.Pair::variantIndex).distinct().count() == variants,
                    "each item and variant must be represented");
            }
        }
    }

    private static void verifyCreateExclusionIndex() {
        String item = new String("ore");
        String other = new String("ore");
        var source = List.of(1, 2, 3, 4, 5, 6, 7);
        var index = new CreateRecipeExclusions<>(source, recipe -> switch (recipe) {
            case 1, 5, 7 -> null;
            case 2, 3 -> item;
            default -> other;
        });
        List<Integer> seen = new ArrayList<>();
        index.candidates(item).forEachRemaining(seen::add);
        check(seen.equals(List.of(1, 2, 3, 5, 7)), "Create preserves ordered dynamic predicates and item identity");
        seen.clear();
        index.candidates(new Object()).forEachRemaining(seen::add);
        check(seen.equals(List.of(1, 5, 7)), "unknown ingredients remain visible even on a miss");
        seen.clear();
        index.candidates(null).forEachRemaining(seen::add);
        check(seen.equals(source), "unknown probe runs the unmodified comparison");
        ResourceRevision.advance();
        seen.clear();
        index.candidates(item).forEachRemaining(seen::add);
        check(seen.equals(source), "Create falls back after a reload");
    }

    private static void verifyRegistrationBatches() {
        int limit = GtceuRecipeRegistrationBatcher.BATCH_SIZE;
        List<Integer> values = java.util.stream.IntStream.range(0, 2 * limit + 1).boxed().toList();
        check(!GtceuRecipeRegistrationBatcher.isBatched(
            GtceuRecipeRegistrationBatcher.prepare(values.subList(0, limit))), "small registrations use a snapshot");
        // Registration, retries by the caller, and random access must not re-enumerate the source.
        int[] traversals = {0};
        var source = new java.util.AbstractCollection<Integer>() {
            @Override public int size() { return values.size(); }
            @Override public java.util.Iterator<Integer> iterator() {
                traversals[0]++;
                return values.iterator();
            }
        };
        var recipes = GtceuRecipeRegistrationBatcher.prepare(source);
        check(recipes.get(2 * limit) == values.get(2 * limit) && recipes.get(limit) == values.get(limit),
            "identity at chunk boundaries");
        List<Integer> seen = new ArrayList<>();
        int count = GtceuRecipeRegistrationBatcher.forEachBatch(recipes, batch -> {
            check(batch.size() == Math.min(limit, values.size() - seen.size()), "batch size");
            seen.addAll(batch);
        });
        check(count == 3 && seen.equals(values) && traversals[0] == 1, "validate and snapshot in one ordered pass");
        RuntimeException failure = new IllegalStateException("second batch failed");
        List<Integer> starts = new ArrayList<>();
        try {
            GtceuRecipeRegistrationBatcher.forEachBatch(recipes, batch -> {
                starts.add(batch.get(0));
                if (starts.size() == 2) {
                    throw failure;
                }
            });
            throw new AssertionError("registration error was swallowed");
        } catch (RuntimeException caught) {
            check(caught == failure && starts.equals(List.of(0, limit)), "no replay or later registration on failure");
            check(traversals[0] == 1, "reuse only the original snapshot");
        }
    }

    private static void verifyIndex() {
        var index = new GenerationAwareRecipeIndex<String>();
        String first = new String("sample");
        List<String> recipes = new ArrayList<>(List.of(first));
        check(index.usable(recipes, 1, true) && index.find("sample") == first, "retain JEI recipe identity");
        recipes.add("new");
        index.added(recipes, "new");
        check(index.usable(recipes, 1, true), "addition");
        recipes.remove(first);
        index.removed(recipes, first);
        check(index.find(first) == null && index.usable(recipes, 1, true), "removal");
        recipes.clear();
        check(!index.usable(recipes, 1, true) && index.broken(), "mutation without hook disables the index");
        index.clear(2);
        check(!index.broken() && !index.prepare(recipes, 1, true), "ignore old generation after teardown");
        check(index.usable(List.of(first), 2, true), "new generation can build again");
    }

    @SuppressWarnings("unchecked")
    private static void verifyTeardown() throws Exception {
        long generation = JeiOptRuntimeState.currentGeneration();
        var field = BrewingRecipeIndex.class.getDeclaredField("INDEX");
        field.setAccessible(true);
        var index = (GenerationAwareRecipeIndex<Object>) field.get(null);
        var recipes = new ArrayList<>();
        for (int i = 0; i < 10000; i++) {
            recipes.add(new Object());
        }
        check(index.usable(recipes, generation, true), "populate runtime index");
        var tracked = GenerationAwareRecipeIndex.class.getDeclaredField("trackedRecipes");
        var map = GenerationAwareRecipeIndex.class.getDeclaredField("recipesByIdentity");
        tracked.setAccessible(true);
        map.setAccessible(true);
        Object before = map.get(index);
        CompletableFuture<Void> oldTask = new CompletableFuture<>();
        CompletableFuture<Void> lateTask = new CompletableFuture<>();
        JeiOptRuntimeState.track(generation, oldTask);
        oldTask.whenComplete((value, error) -> JeiOptRuntimeState.track(generation, lateTask));
        JeiOptStartupDriver.onJeiStopping();
        check(oldTask.isCancelled() && lateTask.isCancelled(), "callbacks cannot register stale generation work");
        check(tracked.get(index) == null && map.get(index) != before && ((Map<?, ?>) map.get(index)).isEmpty(),
            "disconnect must release the collection, index and old backing storage");
        check(!index.prepare(recipes, generation, true), "late worker cannot restore a stale index");
        check(!JeiOptRuntimeState.hasRuntimeUnloadedOnce(), "stop before the first start is not a reload");
    }

    private static void verifyReentrantTeardown() {
        CompletableFuture<Void> old = new CompletableFuture<>();
        CompletableFuture<Void> replacement = new CompletableFuture<>();
        JeiOptRuntimeState.track(JeiOptRuntimeState.currentGeneration(), old);
        old.whenComplete((ignored, failure) -> {
            long newer = JeiOptRuntimeState.invalidateAndGetGeneration();
            JeiOptClientTickQueue.enqueue(newer, replacement, () -> true);
        });
        JeiOptStartupDriver.onJeiStopping();
        check(old.isCancelled() && !replacement.isDone() && JeiOptClientTickQueue.size() == 1,
            "reentrant generation change protects new work from the earlier teardown");
        JeiOptClientTickQueue.clear();
        check(replacement.isCancelled(), "the new owner can retire its own work");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) {
            throw new AssertionError(reason);
        }
    }
}

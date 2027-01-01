package com.tonywww.jeioptimize.platform.recipe.client;

import com.tonywww.jeioptimize.core.diagnostics.client.RecipeWork;
import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;
import com.tonywww.jeioptimize.platform.diagnostics.client.TraceKeys;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.library.gui.recipes.supplier.builder.IngredientSlotBuilder;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** Snapshot the already-filled JEI builder. Never resolve a display, create a recipe or request a second layout. */
public final class SupplierEvidence {
    private SupplierEvidence() {}

    public static void capture(Map<?, ?> byRole, List<? extends List<?>> links) {
        try {
            var trace = StartupTrace.ENABLED ? StartupTrace.currentRecipe() : null;
            IdentityHashMap<Object, Integer> numbers = trace == null ? null : new IdentityHashMap<>();
            for (var entry : byRole.entrySet()) {
                Object value = entry.getValue();
                if (value instanceof List<?> slots) {
                    for (Object slot : slots) collect(trace, numbers, entry.getKey().toString(), slot);
                } else {
                    // Older JEI already collapsed the slots of a role by this point.
                    collect(trace, numbers, "combined/" + entry.getKey(), value);
                }
            }
            RecipeWork.links(links.size());
            if (trace != null) {
                int group = 0;
                for (List<?> link : links) {
                    int pos = 0;
                    for (Object slot : link) {
                        trace.field("link", group, pos++, numbers.getOrDefault(slot, -1));
                    }
                    group++;
                }
            }
        } catch (RuntimeException | LinkageError unsupported) {
            if (StartupTrace.ENABLED) StartupTrace.row("error", "supplier-slots", unsupported.getClass().getName());
            RecipeWork.path("unknownSlots", 0);
        }
    }

    private static void collect(StartupTrace.Recipe trace, IdentityHashMap<Object, Integer> numbers,
                                String role, Object rawSlot) {
        if (rawSlot == null || rawSlot.getClass() != IngredientSlotBuilder.class) {
            if (trace != null) trace.field("slot", role, "unresolved/builder");
            return;
        }
        IngredientSlotBuilder slot = (IngredientSlotBuilder) rawSlot;
        //? if >=26.1 {
        /*var values = slot.getAllSlotIngredients();
        *///?} else {
        var values = slot.getAllIngredients();
        //?}
        RecipeWork.slot(values.size());
        if (trace == null) return;
        int number = numbers.computeIfAbsent(slot, ignored -> numbers.size());
        trace.field("slot", role, number, values.size(), trace.invisible(slot));
        for (var value : values) {
            ITypedIngredient<?> typed;
            String display;
            //? if >=26.1 {
            /*typed = value == null ? null : value.typedIngredient();
            var data = value == null ? null : value.slotDisplayData();
            display = data == null ? "none" : TraceKeys.type(data) + "/" + data.info().matchesAllSubtypes();
            *///?} else {
            typed = value;
            display = "none";
            //?}
            trace.option(role, number, typed, display);
        }
        trace.endSlot(role, number);
    }
}

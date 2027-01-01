package com.tonywww.jeioptimize.platform.dev.client;

import com.tonywww.jeioptimize.platform.diagnostics.client.TraceKeys;
import com.tonywww.jeioptimize.platform.diagnostics.client.StartupTrace;
import com.google.gson.JsonElement;
import com.tonywww.jeioptimize.platform.id.GameIds;
import com.mojang.serialization.JsonOps;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.runtime.IJeiRuntime;
//? if neoforge {
/*import net.minecraft.client.Minecraft;
*///?}
import net.minecraft.world.item.ItemStack;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;

/** Benchmark only. Hash ordered, complete stacks and JEI's grouping of equal ingredient UIDs. */
public record ResultDigest(String ordered, String itemOrder, String itemCounts, String stackMultiset) {
    public static ResultDigest of(IJeiRuntime runtime, List<ItemStack> stacks) {
        return of(runtime, stacks, null);
    }

    public static ResultDigest of(IJeiRuntime runtime, List<ItemStack> stacks, String tracePass) {
        MessageDigest digest = sha256();
        MessageDigest items = sha256();
        List<String> ids = new ArrayList<>(stacks.size());
        List<String> encoded = new ArrayList<>(stacks.size());
        var helper = runtime.getIngredientManager().getIngredientHelper(VanillaTypes.ITEM_STACK);
        var groups = new HashMap<Object, Integer>();
        //? if forge {
        var ops = JsonOps.INSTANCE;
        //?} else {
        /*var ops = Minecraft.getInstance().level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        *///?}
        for (ItemStack stack : stacks) {
            //? if >=26.1 {
            /*Object uid = helper.getUid(stack, UidContext.Ingredient);
            *///?} else {
            Object uid = helper.getUniqueId(stack, UidContext.Ingredient);
            //?}
            // An arbitrary UID's toString or hashCode may include a process-local identity.
            String group = uid instanceof String text ? text : Integer.toString(groups.computeIfAbsent(uid, key -> groups.size()));
            append(digest, group);
            JsonElement data = ItemStack.CODEC.encodeStart(ops, stack).result().orElseThrow();
            String serialized = data.toString();
            append(digest, serialized);
            // Keep the existing ordered UID+stack digest, and distinguish reordering from changed data.
            String item = GameIds.item(stack.getItem()) + "/" + stack.getCount();
            if (tracePass != null) {
                StartupTrace.row("stack", tracePass, ids.size(), item, TraceKeys.stack(stack), TraceKeys.hash(group));
            }
            append(items, item);
            ids.add(item);
            encoded.add(serialized);
        }
        HexFormat hex = HexFormat.of();
        return new ResultDigest(hex.formatHex(digest.digest()), hex.formatHex(items.digest()),
            unordered(ids), unordered(encoded));
    }

    private static String unordered(List<String> values) {
        values.sort(String::compareTo);
        MessageDigest digest = sha256();
        for (String value : values) {
            append(digest, value);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static void append(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update((byte) (bytes.length >>> 24));
        digest.update((byte) (bytes.length >>> 16));
        digest.update((byte) (bytes.length >>> 8));
        digest.update((byte) bytes.length);
        digest.update(bytes);
    }
}

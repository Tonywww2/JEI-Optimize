package com.tonywww.jeioptimize.platform.diagnostics.client;

import com.tonywww.jeioptimize.platform.id.GameIds;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
//? if forge {
import net.minecraftforge.fluids.FluidStack;
//?} else {
/*import net.neoforged.neoforge.fluids.FluidStack;
*///?}

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** Opt-in diagnostics only. Never put serialized stacks or third-party UID text in the trace. */
public final class TraceKeys {
    private TraceKeys() {}

    public static String stack(ItemStack stack) {
        try {
            if (stack.isEmpty()) return "empty";
            //? if forge {
            // Include numeric tag types and Forge capabilities. The SNBT visitor sorts compound keys.
            String serialized = stack.save(new net.minecraft.nbt.CompoundTag()).getAsString();
            //?} else {
            /*var registry = net.minecraft.client.Minecraft.getInstance().level.registryAccess();
            var ops = registry.createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
            var data = ItemStack.CODEC.encodeStart(ops, stack).result().orElseThrow();
            String serialized = canonical(data).toString();
            *///?}
            return hash(GameIds.item(stack.getItem()) + "/" + stack.getCount() + "/" + serialized);
        } catch (RuntimeException | LinkageError failure) {
            return "unresolved/stack/" + failure.getClass().getName();
        }
    }

    //? if neoforge {
    /*private static com.google.gson.JsonElement canonical(com.google.gson.JsonElement value) {
        if (value.isJsonObject()) {
            var result = new com.google.gson.JsonObject();
            value.getAsJsonObject().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey())
                .forEach(e -> result.add(e.getKey(), canonical(e.getValue())));
            return result;
        }
        if (value.isJsonArray()) {
            var result = new com.google.gson.JsonArray();
            for (var element : value.getAsJsonArray()) result.add(canonical(element));
            return result;
        }
        return value;
    }
    *///?}

    public static String recipe(Object value) {
        try {
            //? if forge {
            if (value instanceof net.minecraft.world.item.enchantment.Enchantment enchantment) {
                var id = BuiltInRegistries.ENCHANTMENT.getKey(enchantment);
                if (id != null) return "enchantment/" + id;
            }
            if (value instanceof net.minecraft.world.item.crafting.Recipe<?> recipe) {
                var id = recipe.getId();
                if (id != null) return id.toString();
            }
            //?} else {
            /*if (value instanceof net.minecraft.world.item.crafting.RecipeHolder<?> holder) {
                return holder.id().toString();
            }
            *///?}
        } catch (RuntimeException | LinkageError ignored) {
            // Generated recipes may have no registry entry.
        }
        return "unresolved/" + type(value);
    }

    public static String type(Object value) {
        if (value == null) return "null";
        String name = value.getClass().getName();
        int lambda = name.indexOf("$$Lambda");
        return lambda < 0 ? name : "unresolved/" + name.substring(0, lambda) + "/lambda";
    }

    public static String uid(Object value) {
        if (value == null) return "null";
        if (value instanceof String s) return "text/" + hash(s);
        if (value instanceof ResourceLocation id) return "id/" + id;
        if (value instanceof Item item) return "item/" + GameIds.item(item);
        if (value instanceof Fluid fluid) return "fluid/" + BuiltInRegistries.FLUID.getKey(fluid);
        if (value instanceof ItemStack stack) return "stack/" + stack(stack);
        if (value instanceof FluidStack fluid) {
            try {
                if (fluid.isEmpty()) return "fluid-stack/empty";
                //? if forge {
                String serialized = fluid.writeToNBT(new net.minecraft.nbt.CompoundTag()).getAsString();
                //?} else {
                /*var registry = net.minecraft.client.Minecraft.getInstance().level.registryAccess();
                var ops = registry.createSerializationContext(com.mojang.serialization.JsonOps.INSTANCE);
                String serialized = canonical(FluidStack.CODEC.encodeStart(ops, fluid).result().orElseThrow()).toString();
                *///?}
                return "fluid-stack/" + hash(serialized);
            } catch (RuntimeException | LinkageError failure) {
                return "unresolved/fluid-stack/" + failure.getClass().getName();
            }
        }
        return "unresolved/" + type(value);
    }

    static MessageDigest digest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException unavailable) {
            throw new IllegalStateException(unavailable);
        }
    }

    static void append(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update((byte) (bytes.length >>> 24));
        digest.update((byte) (bytes.length >>> 16));
        digest.update((byte) (bytes.length >>> 8));
        digest.update((byte) bytes.length);
        digest.update(bytes);
    }

    static String hex(MessageDigest digest) {
        return HexFormat.of().formatHex(digest.digest());
    }

    public static String hash(String value) {
        return HexFormat.of().formatHex(digest().digest(value.getBytes(StandardCharsets.UTF_8)));
    }
}

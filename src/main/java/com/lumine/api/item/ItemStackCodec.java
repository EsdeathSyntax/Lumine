package com.lumine.api.item;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

public final class ItemStackCodec {

    private static final Gson GSON = new Gson();

    private ItemStackCodec() {}

    public static ItemStack create(String identifier, int count, String nbt) {
        ResourceLocation id = ResourceLocation.tryParse(identifier);

        if (id == null || !ForgeRegistries.ITEMS.containsKey(id)) {
            throw new IllegalArgumentException("Unknown item: " + identifier);
        }

        if (count < 0) {
            throw new IllegalArgumentException("Invalid item count: " + count);
        }

        var item = ForgeRegistries.ITEMS.getValue(id);

        if (item == null || item == Items.AIR || count == 0) {
            return ItemStack.EMPTY;
        }

        ItemStack stack = new ItemStack(item, count);

        if (nbt != null && !nbt.isBlank()) {
            try {
                stack.setTag(TagParser.parseTag(nbt));
            } catch (CommandSyntaxException e) {
                throw new IllegalArgumentException(
                    "Invalid item NBT: " + nbt,
                    e
                );
            }
        }

        return stack;
    }

    public static ItemStack decode(String json) {
        JsonObject data = JsonParser.parseString(json).getAsJsonObject();

        return create(
            data.get("id").getAsString(),
            data.has("count") ? data.get("count").getAsInt() : 1,
            data.has("nbt") && !data.get("nbt").isJsonNull()
                ? data.get("nbt").getAsString()
                : ""
        );
    }

    public static String encode(ItemStack stack) {
        JsonObject data = new JsonObject();

        var id = ForgeRegistries.ITEMS.getKey(stack.getItem());

        data.addProperty("id", id == null ? "minecraft:air" : id.toString());

        data.addProperty("count", stack.getCount());

        data.addProperty(
            "nbt",
            stack.hasTag() ? stack.getTag().toString() : ""
        );

        return GSON.toJson(data);
    }
}

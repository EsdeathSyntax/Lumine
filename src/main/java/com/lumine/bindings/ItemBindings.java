package com.lumine.bindings;

import com.google.gson.JsonObject;
import com.lumine.api.item.ItemStackCodec;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

public final class ItemBindings {

    private ItemBindings() {}

    public static String call(
        String operation,
        String[] args
    ) throws Exception {
        return switch (operation) {
            case "item.exists" -> {
                ResourceLocation id = ResourceLocation.tryParse(args[0]);

                yield Boolean.toString(
                    id != null && ForgeRegistries.ITEMS.containsKey(id)
                );
            }
            case "item.create" -> {
                ItemStack stack = ItemStackCodec.create(
                    args[0],
                    Integer.parseInt(args[1]),
                    args.length > 2 ? args[2] : ""
                );

                yield ItemStackCodec.encode(stack);
            }
            case "item.info" -> {
                ItemStack stack = ItemStackCodec.decode(args[0]);

                JsonObject info = new JsonObject();

                info.addProperty(
                    "displayName",
                    stack.getHoverName().getString()
                );

                info.addProperty("maxStackSize", stack.getMaxStackSize());

                info.addProperty("maxDamage", stack.getMaxDamage());

                info.addProperty("damage", stack.getDamageValue());

                info.addProperty(
                    "rarity",
                    stack.getRarity().name().toLowerCase(java.util.Locale.ROOT)
                );

                info.addProperty("translationKey", stack.getDescriptionId());

                info.addProperty("damageable", stack.isDamageableItem());

                info.addProperty("stackable", stack.isStackable());

                info.addProperty("edible", stack.isEdible());

                yield info.toString();
            }
            case "item.hasTag" -> {
                ItemStack stack = ItemStackCodec.decode(args[0]);

                String selector = args[1];

                if (selector.startsWith("#")) {
                    selector = selector.substring(1);
                }

                ResourceLocation id = ResourceLocation.tryParse(selector);

                yield Boolean.toString(
                    id != null && stack.is(TagKey.create(Registries.ITEM, id))
                );
            }
            case "item.containsNbt" -> {
                ItemStack stack = ItemStackCodec.decode(args[0]);

                var required = TagParser.parseTag(args[1]);

                yield Boolean.toString(
                    required.isEmpty() ||
                        (stack.hasTag() &&
                            NbtUtils.compareNbt(required, stack.getTag(), true))
                );
            }
            case "item.matches" -> {
                ItemStack first = ItemStackCodec.decode(args[0]);
                ItemStack second = ItemStackCodec.decode(args[1]);

                yield Boolean.toString(ItemStack.isSameItem(first, second));
            }
            case "item.strictMatches" -> {
                ItemStack first = ItemStackCodec.decode(args[0]);
                ItemStack second = ItemStackCodec.decode(args[1]);

                yield Boolean.toString(
                    ItemStack.isSameItemSameTags(first, second)
                );
            }
            default -> throw new IllegalArgumentException(
                "Unknown item operation: " + operation
            );
        };
    }
}

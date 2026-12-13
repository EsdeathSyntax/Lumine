package com.lumine.content;

import java.util.Locale;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.loading.FMLEnvironment;

public final class ItemContent {

    private ItemContent() {}

    public static Item.Properties createProperties(ContentProperties data) {
        Item.Properties properties = new Item.Properties();

        int durability = data.integer("durability", 0);

        if (durability > 0) {
            properties.durability(durability);
        } else {
            int stackSize = data.integer("maxStackSize", 64);

            if (stackSize < 1 || stackSize > 64) {
                throw new IllegalArgumentException(
                    "Invalid maximum stack size: " + stackSize
                );
            }

            properties.stacksTo(stackSize);
        }

        String rarity = data.string("rarity", "common");

        properties.rarity(Rarity.valueOf(rarity.toUpperCase(Locale.ROOT)));

        if (data.bool("fireResistant", false)) {
            properties.fireResistant();
        }

        if (data.hasPrefix("food")) {
            FoodProperties.Builder food = new FoodProperties.Builder();

            food.nutrition(data.integer("food.nutrition", 4));
            food.saturationMod(data.decimal("food.saturation", 0.6f));

            if (data.bool("food.alwaysEat", false)) {
                food.alwaysEat();
            }

            if (data.bool("food.fast", false)) {
                food.fast();
            }

            if (data.bool("food.meat", false)) {
                food.meat();
            }

            properties.food(food.build());
        }

        return properties;
    }

    public static Item create(ContentProperties data) {
        return new Item(createProperties(data));
    }

    public static Item create(ResourceLocation id, ContentProperties data) {
        Item item = create(data);

        if (
            FMLEnvironment.dist == Dist.CLIENT &&
            data.bool("generateModel", true)
        ) {
            ItemModelGenerator.generate(
                id,
                data.string("modelParent", "minecraft:item/generated"),
                data.string(
                    "texture",
                    id.getNamespace() + ":item/" + id.getPath()
                )
            );
        }

        return item;
    }
}

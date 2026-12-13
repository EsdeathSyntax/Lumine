package com.lumine.bindings;

import com.lumine.api.BindingRegistry;
import com.lumine.api.LuminePlugin;

import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.IForgeRegistry;

public final class RegistryBindings implements LuminePlugin {

    @Override
    public String getId() {
        return "registry";
    }

    private static IForgeRegistry<?> getRegistry(String type) {
        return switch (type) {
            case "item" -> ForgeRegistries.ITEMS;
            case "block" -> ForgeRegistries.BLOCKS;
            case "fluid" -> ForgeRegistries.FLUIDS;
            case "entity" -> ForgeRegistries.ENTITY_TYPES;
            case "effect" -> ForgeRegistries.MOB_EFFECTS;
            case "enchantment" -> ForgeRegistries.ENCHANTMENTS;
            case "potion" -> ForgeRegistries.POTIONS;
            case "sound" -> ForgeRegistries.SOUND_EVENTS;
            case "recipe_serializer" ->
                ForgeRegistries.RECIPE_SERIALIZERS;

            default -> throw new IllegalArgumentException(
                "Unknown registry type: " + type
            );
        };
    }

    @Override
    public void registerBindings(BindingRegistry registry) {

        registry.register(
            "registry.exists", 2,
            args -> {
                ResourceLocation id =
                    ResourceLocation.tryParse(args[1]);

                return Boolean.toString(
                    id != null
                    && getRegistry(args[0]).containsKey(id)
                );
            }
        );

        registry.register(
            "registry.count", 1,
            args -> Integer.toString(
                getRegistry(args[0]).getKeys().size()
            )
        );

        registry.register(
            "registry.list", 2,
            args -> String.join(
                "\n",
                getRegistry(args[0])
                    .getKeys()
                    .stream()
                    .filter(id ->
                        args[1].isEmpty()
                        || id.getNamespace().equals(args[1])
                    )
                    .map(ResourceLocation::toString)
                    .sorted()
                    .toList()
            )
        );
    }
}

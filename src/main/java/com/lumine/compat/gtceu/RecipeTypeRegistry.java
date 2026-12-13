package com.lumine.compat.gtceu;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.recipe.GTRecipeSerializer;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.lumine.forge.Lumine;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

final class RecipeTypeRegistry {

    private RecipeTypeRegistry() {}

    static void registerAll(List<GTCEuContentRegistry.Entry> definitions) {
        for (var entry : definitions) {
            var o = entry.options();

            int itemInputs = Fields.integer(o, "itemInputs", 2, 0, 64);

            int itemOutputs = Fields.integer(o, "itemOutputs", 2, 0, 64);

            int fluidInputs = Fields.integer(o, "fluidInputs", 0, 0, 64);

            int fluidOutputs = Fields.integer(o, "fluidOutputs", 0, 0, 64);

            IO energyIO = parseEnergyIO(Fields.str(o, "energyIO", "in"));

            String group = Fields.str(o, "group", "multiblock");

            var type = new GTRecipeType(entry.id(), group)
                .setMaxIOSize(
                    itemInputs,
                    itemOutputs,
                    fluidInputs,
                    fluidOutputs
                )
                .setEUIO(energyIO);

            type.setIconSupplier(() -> {
                var machine = GTRegistries.MACHINES.get(entry.id());

                return machine == null ? ItemStack.EMPTY : machine.asStack();
            });

            GTRegistries.register(
                BuiltInRegistries.RECIPE_TYPE,
                entry.id(),
                type
            );

            GTRegistries.register(
                BuiltInRegistries.RECIPE_SERIALIZER,
                entry.id(),
                new GTRecipeSerializer()
            );

            GTRegistries.RECIPE_TYPES.register(entry.id(), type);

            Lumine.LOGGER.info(
                "[Lumine; GTCEu] Registered recipe type {} " +
                    "(items: {}/{}, fluids: {}/{}, energy: {})",
                entry.id(),
                itemInputs,
                itemOutputs,
                fluidInputs,
                fluidOutputs,
                energyIO
            );
        }
    }

    private static IO parseEnergyIO(String value) {
        return switch (value.toLowerCase(Locale.ROOT)) {
            case "in", "input" -> IO.IN;
            case "out", "output" -> IO.OUT;
            case "both" -> IO.BOTH;
            default -> throw new IllegalArgumentException(
                "Invalid recipe type energyIO: " + value
            );
        };
    }

    static GTRecipeType resolve(ResourceLocation id) {
        var type = GTRegistries.RECIPE_TYPES.get(id);

        if (type == null) {
            throw new IllegalArgumentException("Unknown GT recipe type: " + id);
        }

        return type;
    }
}

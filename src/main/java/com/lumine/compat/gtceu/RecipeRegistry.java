package com.lumine.compat.gtceu;

import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.recipes.FinishedRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

final class RecipeRegistry {

    static Map<ResourceLocation, JsonObject> serialize(
        List<GTCEuContentRegistry.Entry> entries
    ) {
        Map<ResourceLocation, JsonObject> recipes = new LinkedHashMap<>();

        for (var entry : entries) {
            ResourceLocation typeId = Fields.id(
                Fields.str(entry.options(), "type", null)
            );

            addAll(List.of(entry), recipe -> {
                ResourceLocation id = recipe.getId();
                JsonObject json = recipe.serializeRecipe();

                json.addProperty("type", typeId.toString());

                if (recipes.putIfAbsent(id, json) != null) {
                    throw new IllegalArgumentException(
                        "Duplicate serialized recipe: " + id
                    );
                }
            });
        }

        return Map.copyOf(recipes);
    }

    static void addAll(
        List<GTCEuContentRegistry.Entry> entries,
        Consumer<FinishedRecipe> provider
    ) {
        for (var e : entries) {
            var o = e.options();
            var b = RecipeTypeRegistry.resolve(
                Fields.id(Fields.str(o, "type", null))
            ).recipeBuilder(e.id());
            for (var element : Fields.list(o, "itemInputs")) {
                JsonObject item = element.getAsJsonObject();
                String id = Fields.str(item, "id", null);
                int count = Fields.integer(
                    item,
                    "count",
                    1,
                    1,
                    Integer.MAX_VALUE
                );
                if (id.startsWith("#")) b.inputItems(
                    TagKey.create(Registries.ITEM, Fields.id(id.substring(1))),
                    count
                );
                else b.inputItems(stack(id, count));
            }
            for (var element : Fields.list(o, "itemOutputs")) {
                var item = element.getAsJsonObject();
                b.outputItems(
                    stack(
                        Fields.str(item, "id", null),
                        Fields.integer(item, "count", 1, 1, Integer.MAX_VALUE)
                    )
                );
            }
            for (var element : Fields.list(o, "fluidInputs"))
                b.inputFluids(fluid(element.getAsJsonObject()));
            for (var element : Fields.list(o, "fluidOutputs"))
                b.outputFluids(fluid(element.getAsJsonObject()));
            b.duration(Fields.integer(o, "duration", 200, 1, Integer.MAX_VALUE))
                .EUt(
                    Fields.integer(
                        o,
                        "EUt",
                        32,
                        -Integer.MAX_VALUE,
                        Integer.MAX_VALUE
                    )
                )
                .save(provider);
        }
    }

    private static ItemStack stack(String name, int count) {
        var id = Fields.id(name);
        if (
            !ForgeRegistries.ITEMS.containsKey(id)
        ) throw new IllegalArgumentException("Unknown item: " + id);
        var stack = new ItemStack(ForgeRegistries.ITEMS.getValue(id), count);
        if (stack.isEmpty()) throw new IllegalArgumentException(
            "Empty item: " + id
        );
        return stack;
    }

    private static FluidStack fluid(JsonObject o) {
        var id = Fields.id(Fields.str(o, "id", null));
        if (
            !ForgeRegistries.FLUIDS.containsKey(id)
        ) throw new IllegalArgumentException("Unknown fluid: " + id);
        var stack = new FluidStack(
            ForgeRegistries.FLUIDS.getValue(id),
            Fields.integer(o, "amount", 1000, 1, Integer.MAX_VALUE)
        );
        if (stack.isEmpty()) throw new IllegalArgumentException(
            "Empty fluid: " + id
        );
        return stack;
    }
}

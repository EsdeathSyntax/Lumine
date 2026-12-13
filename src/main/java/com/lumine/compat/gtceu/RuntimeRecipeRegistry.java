package com.lumine.compat.gtceu;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.lumine.forge.Lumine;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

final class RuntimeRecipeRegistry {

    private static final int MAX_RECIPES = 4096;
    private static final int MAX_JSON_LENGTH = 131072;

    private record Snapshot(
        List<GTCEuContentRegistry.Entry> entries,
        Map<ResourceLocation, JsonObject> recipes
    ) {
        private static final Snapshot EMPTY = new Snapshot(List.of(), Map.of());
    }

    private static Map<ResourceLocation, GTCEuContentRegistry.Entry> pending;

    private static volatile Snapshot active = Snapshot.EMPTY;
    private static volatile Snapshot prepared;

    private RuntimeRecipeRegistry() {}

    static synchronized void begin() {
        if (pending != null || prepared != null) {
            throw new IllegalStateException(
                "A GTCEu recipe reload is already active"
            );
        }

        pending = new LinkedHashMap<>();
    }

    static synchronized ResourceLocation add(String name, String json) {
        if (pending == null || prepared != null) {
            throw new IllegalStateException(
                "GTCEu recipes can only be registered " +
                    "while loading server scripts"
            );
        }

        if (json.length() > MAX_JSON_LENGTH) {
            throw new IllegalArgumentException(
                "GTCEu recipe definition too large"
            );
        }

        ResourceLocation id = Fields.ownId(name);

        JsonObject options = JsonParser.parseString(json).getAsJsonObject();

        if (pending.size() >= MAX_RECIPES) {
            throw new IllegalArgumentException("Too many GTCEu recipes");
        }

        for (var entry : GTCEuContentRegistry.INSTANCE.recipes()) {
            if (entry.id().equals(id)) {
                throw new IllegalArgumentException(
                    "Recipe conflicts with startup recipe: " + id
                );
            }
        }

        var entry = new GTCEuContentRegistry.Entry(id, options);

        if (pending.putIfAbsent(id, entry) != null) {
            throw new IllegalArgumentException("Duplicate GTCEu recipe: " + id);
        }

        Lumine.LOGGER.info("[Lumine; GTCEu] Staged runtime recipe {}", id);

        return id;
    }

    static synchronized void prepare() {
        if (pending == null || prepared != null) {
            throw new IllegalStateException(
                "No unprepared GTCEu recipe reload is active"
            );
        }

        var entries = List.copyOf(pending.values());

        var recipes = RecipeRegistry.serialize(entries);

        prepared = new Snapshot(entries, Map.copyOf(recipes));

        Lumine.LOGGER.info(
            "[Lumine; GTCEu] Prepared {} runtime recipes",
            recipes.size()
        );

        recipes.forEach((id, json) -> {
            Lumine.LOGGER.info("[Lumine; GTCEu] Serialized {}: {}", id, json);
        });
    }

    static synchronized void commit() {
        if (prepared == null) {
            throw new IllegalStateException(
                "GTCEu recipes have not been prepared"
            );
        }

        active = prepared;

        prepared = null;
        pending = null;

        Lumine.LOGGER.info(
            "[Lumine; GTCEu] Committed {} runtime recipes",
            active.recipes().size()
        );
    }

    static synchronized void abort() {
        prepared = null;
        pending = null;
    }

    private static Snapshot getSnapshot() {
        var candidate = prepared;

        return candidate != null ? candidate : active;
    }

    static List<GTCEuContentRegistry.Entry> getEntries() {
        return getSnapshot().entries();
    }

    static Map<ResourceLocation, JsonObject> getRecipes() {
        Map<ResourceLocation, JsonObject> result = new LinkedHashMap<>();

        getSnapshot()
            .recipes()
            .forEach((id, json) -> {
                result.put(id, json.deepCopy());
            });

        return result;
    }

    static synchronized void clear() {
        prepared = null;
        pending = null;
        active = Snapshot.EMPTY;
    }
}

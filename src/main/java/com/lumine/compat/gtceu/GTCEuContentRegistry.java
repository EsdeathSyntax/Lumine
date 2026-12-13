package com.lumine.compat.gtceu;

import com.google.gson.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

final class GTCEuContentRegistry {
    static final GTCEuContentRegistry INSTANCE = new GTCEuContentRegistry();
    record Entry(ResourceLocation id, JsonObject options) {}
    private final Map<ResourceLocation,Entry> types = new LinkedHashMap<>(), recipes = new LinkedHashMap<>();
    private final Map<ResourceLocation,MultiblockDefinition> machines = new LinkedHashMap<>();
    private boolean frozen;
    synchronized ResourceLocation add(String op, String name, String json) {
        if (frozen) throw new IllegalStateException("GregTech content frozen");
        ResourceLocation id = Fields.ownId(name);
        if (json.length() > 131072) throw new IllegalArgumentException("Definition too large");
        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        switch (op) {
            case "gtceu.recipeType" -> insert(types,id,new Entry(id,o));
            case "gtceu.recipe" -> insert(recipes,id,new Entry(id,o));
            case "gtceu.multiblock" -> insert(machines,id,MultiblockDefinition.parse(id,o));
            default -> throw new IllegalArgumentException("Unknown operation " + op);
        }
        return id;
    }
    private static <T> void insert(Map<ResourceLocation,T> map, ResourceLocation id,T value) {
        if (map.size() >= 4096 || map.putIfAbsent(id,value) != null)
            throw new IllegalArgumentException("Duplicate or excessive GTCEu entries: " + id);
    }
    synchronized void freeze() { frozen = true; }
    synchronized List<Entry> types() { return List.copyOf(types.values()); }
    synchronized List<Entry> recipes() { return List.copyOf(recipes.values()); }
    synchronized List<MultiblockDefinition> machines() { return List.copyOf(machines.values()); }
}

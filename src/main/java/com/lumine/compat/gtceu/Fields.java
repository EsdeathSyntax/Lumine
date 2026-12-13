package com.lumine.compat.gtceu;
import com.google.gson.*;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

final class Fields {
    static ResourceLocation id(String value) {
        ResourceLocation id = ResourceLocation.tryParse(value);
        if (id == null || id.getPath().isEmpty()) throw new IllegalArgumentException("Invalid ID: " + value);
        return id;
    }
    static ResourceLocation ownId(String value) {
        ResourceLocation id = id(value.contains(":") ? value : "lumine:" + value);
        if (!id.getNamespace().equals("lumine") || !id.getPath().matches("[a-z0-9_]+"))
            throw new IllegalArgumentException("Expected lumine:simple_name: " + value);
        return id;
    }
    static String str(JsonObject o,String key,String fallback) {
        if (!o.has(key)) {
            if (fallback == null) throw new IllegalArgumentException("Missing " + key);
            return fallback;
        }
        JsonElement e=o.get(key);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("Expected string: " + key);
        return e.getAsString();
    }
    static int integer(JsonObject o,String key,int fallback,int min,int max) {
        if (!o.has(key)) return fallback;
        JsonElement e=o.get(key);
        if (!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("Expected integer: " + key);
        int n=e.getAsBigDecimal().intValueExact();
        if(n<min || n>max) throw new IllegalArgumentException("Out of range: "+key);
        return n;
    }
    static List<JsonElement> list(JsonObject o,String key) {
        if(!o.has(key)) return List.of();
        if(o.get(key).isJsonObject() && o.getAsJsonObject(key).size()==0) return List.of();
        List<JsonElement> out=new ArrayList<>();
        o.getAsJsonArray(key).forEach(out::add);
        return out;
    }
    static List<String> strings(JsonObject o,String key) {
        return list(o,key).stream().map(e -> {
            if(!e.isJsonPrimitive() || !e.getAsJsonPrimitive().isString()) throw new IllegalArgumentException("Expected strings: "+key);
            return e.getAsString();
        }).toList();
    }
}

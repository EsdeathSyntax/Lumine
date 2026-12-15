package com.lumine.content.hazard;

import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;

public record HazardDefinition(
    Type type,
    ResourceLocation id,
    boolean tag,
    float damage,
    int interval,
    ResourceLocation damageType,
    boolean held,
    boolean inventory,
    boolean contact,
    ResourceLocation protectionTag,
    int protectionPieces
) {
    public enum Type {
        ITEM,
        FLUID,
    }

    public HazardDefinition {
        if (!Float.isFinite(damage) || damage <= 0) {
            throw new IllegalArgumentException("Invalid hazard damage");
        }

        if (interval < 1) {
            throw new IllegalArgumentException("Invalid hazard interval");
        }

        if (protectionPieces < 1 || protectionPieces > 4) {
            throw new IllegalArgumentException(
                "Protection pieces must be between 1 and 4"
            );
        }
    }

    public static HazardDefinition parse(
        Type type,
        String selector,
        JsonObject options
    ) {
        boolean tag = selector.startsWith("#");

        ResourceLocation id = ResourceLocation.tryParse(
            tag ? selector.substring(1) : selector
        );

        String protection = string(options, "protectionTag", "");

        return new HazardDefinition(
            type,
            id,
            tag,

            number(options, "damage", 1),
            integer(options, "interval", 20),

            ResourceLocation.tryParse(
                string(options, "damageType", "minecraft:magic")
            ),

            bool(options, "held", true),
            bool(options, "inventory", false),
            bool(options, "contact", false),

            protection.isEmpty()
                ? null
                : ResourceLocation.tryParse(
                      protection.startsWith("#")
                          ? protection.substring(1)
                          : protection
                  ),

            integer(options, "protectionPieces", 4)
        );
    }

    private static String string(JsonObject o, String key, String fallback) {
        return o.has(key) ? o.get(key).getAsString() : fallback;
    }

    private static boolean bool(JsonObject o, String key, boolean fallback) {
        return o.has(key) ? o.get(key).getAsBoolean() : fallback;
    }

    private static float number(JsonObject o, String key, float fallback) {
        return o.has(key) ? o.get(key).getAsFloat() : fallback;
    }

    private static int integer(JsonObject o, String key, int fallback) {
        return o.has(key) ? o.get(key).getAsInt() : fallback;
    }
}

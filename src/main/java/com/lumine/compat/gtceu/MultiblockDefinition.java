package com.lumine.compat.gtceu;

import com.google.gson.*;
import java.util.*;
import net.minecraft.resources.ResourceLocation;

public record MultiblockDefinition(
    ResourceLocation id,
    String name,
    ResourceLocation casing,
    ResourceLocation casingModel,
    ResourceLocation overlayModel,
    List<ResourceLocation> recipeTypes,
    List<List<String>> pattern,
    Map<Character, JsonObject> predicates,
    String rotation,
    boolean allowFlip,
    List<String> overlayFaces,
    String overclock,
    Boolean generator
) {
    private static final Set<String> VALID_ROTATIONS = Set.of(
        "horizontal",
        "all",
        "none"
    );

    private static final Set<String> VALID_OVERLAY_FACES = Set.of(
        "front",
        "back",
        "side",
        "top",
        "bottom"
    );

    static MultiblockDefinition parse(ResourceLocation id, JsonObject o) {
        List<List<String>> pattern = new ArrayList<>();

        int width = -1;
        int height = -1;
        int controllers = 0;

        Set<Character> symbols = new HashSet<>();

        for (JsonElement aisle : Fields.list(o, "pattern")) {
            List<String> rows = new ArrayList<>();

            for (JsonElement row : aisle.getAsJsonArray()) {
                String s = row.getAsString();

                if (width < 0) {
                    width = s.length();
                }

                if (s.length() != width || width < 1 || width > 32) {
                    throw new IllegalArgumentException(
                        "Invalid row width: " + id
                    );
                }

                for (char c : s.toCharArray()) {
                    symbols.add(c);

                    if (c == 'S') {
                        controllers++;
                    }
                }

                rows.add(s);
            }

            if (height < 0) {
                height = rows.size();
            }

            if (rows.size() != height || height < 1 || height > 32) {
                throw new IllegalArgumentException(
                    "Invalid aisle height: " + id
                );
            }

            pattern.add(List.copyOf(rows));
        }

        if (pattern.isEmpty() || pattern.size() > 32 || controllers != 1) {
            throw new IllegalArgumentException(
                "Expected one S controller and 1–32 aisles"
            );
        }

        Map<Character, JsonObject> predicates = new LinkedHashMap<>();

        JsonObject raw = o.has("predicates")
            ? o.getAsJsonObject("predicates")
            : new JsonObject();

        for (var entry : raw.entrySet()) {
            if (entry.getKey().length() != 1 || entry.getKey().equals("S")) {
                throw new IllegalArgumentException(
                    "S is reserved for controller"
                );
            }

            predicates.put(
                entry.getKey().charAt(0),
                entry.getValue().getAsJsonObject()
            );
        }

        for (char c : symbols) {
            if (c != 'S' && c != ' ' && !predicates.containsKey(c)) {
                throw new IllegalArgumentException("Missing predicate: " + c);
            }
        }

        List<ResourceLocation> types = Fields.strings(o, "recipeTypes")
            .stream()
            .map(Fields::id)
            .toList();

        if (types.isEmpty()) {
            throw new IllegalArgumentException("No recipe types");
        }

        String rotation = Fields.str(o, "rotation", "horizontal").toLowerCase(
            Locale.ROOT
        );

        if (!VALID_ROTATIONS.contains(rotation)) {
            throw new IllegalArgumentException("Invalid rotation: " + rotation);
        }

        boolean allowFlip =
            !o.has("allowFlip") || o.get("allowFlip").getAsBoolean();

        List<String> overlayFaces = o.has("overlayFaces")
            ? Fields.strings(o, "overlayFaces")
                  .stream()
                  .map(face -> face.toLowerCase(Locale.ROOT))
                  .distinct()
                  .toList()
            : List.of("front");

        for (String face : overlayFaces) {
            if (!VALID_OVERLAY_FACES.contains(face)) {
                throw new IllegalArgumentException(
                    "Invalid overlay face: " + face
                );
            }
        }

        String overclock = Fields.str(
            o,
            "overclock",
            "non_perfect"
        ).toLowerCase(Locale.ROOT);

        if (!Set.of("none", "non_perfect", "perfect").contains(overclock)) {
            throw new IllegalArgumentException(
                "Invalid overclock mode: " + overclock
            );
        }

        boolean generator =
            o.has("generator") && o.get("generator").getAsBoolean();

        return new MultiblockDefinition(
            id,
            Fields.str(o, "displayName", id.getPath()),

            Fields.id(Fields.str(o, "casing", null)),

            Fields.id(
                Fields.str(
                    o,
                    "casingModel",
                    "gtceu:block/casings/solid/machine_casing_solid_steel"
                )
            ),

            Fields.id(
                Fields.str(
                    o,
                    "overlayModel",
                    "gtceu:block/multiblock/multi_furnace"
                )
            ),

            types,
            List.copyOf(pattern),
            Map.copyOf(predicates),

            rotation,
            allowFlip,
            List.copyOf(overlayFaces),
            overclock,
            generator
        );
    }
}

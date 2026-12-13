package com.lumine.api.tag;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.LinkedHashMap;
import java.util.Map;

public final class TagDefinition {

    private final Map<String, Boolean> additions = new LinkedHashMap<>();

    private final Map<String, Boolean> removals = new LinkedHashMap<>();

    private boolean replace;

    public void add(String id, boolean required) {
        removals.remove(id);
        additions.put(id, required);
    }

    public void remove(String id, boolean required) {
        additions.remove(id);
        removals.put(id, required);
    }

    public void clear() {
        replace = true;

        additions.clear();
        removals.clear();
    }

    private static JsonArray serialize(Map<String, Boolean> entries) {
        JsonArray array = new JsonArray();

        entries.forEach((id, required) -> {
            if (required) {
                array.add(id);
            } else {
                JsonObject entry = new JsonObject();

                entry.addProperty("id", id);
                entry.addProperty("required", false);

                array.add(entry);
            }
        });

        return array;
    }

    public JsonObject toJson() {
        JsonObject json = new JsonObject();

        json.addProperty("replace", replace);
        json.add("values", serialize(additions));

        if (!removals.isEmpty()) {
            json.add("remove", serialize(removals));
        }

        return json;
    }
}

package com.lumine.content;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ContentProperties {

    private final Map<String, Object> values = new LinkedHashMap<>();

    private boolean frozen;

    public double decimalDouble(String key, double fallback) {
        Object value = values.get(key);

        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    public void set(String key, String type, String value) {
        if (frozen) {
            throw new IllegalStateException("Content properties are frozen");
        }

        Object parsed = switch (type) {
            case "string" -> value;
            case "number" -> Double.parseDouble(value);
            case "boolean" -> Boolean.parseBoolean(value);
            default -> throw new IllegalArgumentException(
                "Unsupported property type: " + type
            );
        };

        if (parsed instanceof Double number && !Double.isFinite(number)) {
            throw new IllegalArgumentException(
                "Invalid numeric property: " + key
            );
        }

        values.put(key, parsed);
    }

    public boolean has(String key) {
        return values.containsKey(key);
    }

    public String string(String key, String fallback) {
        Object value = values.get(key);

        return value instanceof String string ? string : fallback;
    }

    public int integer(String key, int fallback) {
        Object value = values.get(key);

        return value instanceof Number number ? number.intValue() : fallback;
    }

    public float decimal(String key, float fallback) {
        Object value = values.get(key);

        return value instanceof Number number ? number.floatValue() : fallback;
    }

    public boolean bool(String key, boolean fallback) {
        Object value = values.get(key);

        return value instanceof Boolean bool ? bool : fallback;
    }

    public boolean hasPrefix(String prefix) {
        return values
            .keySet()
            .stream()
            .anyMatch(key -> key.startsWith(prefix + "."));
    }

    public List<String> stringList(String prefix) {
        return values
            .entrySet()
            .stream()
            .filter(entry -> entry.getKey().startsWith(prefix + "."))
            .filter(entry -> entry.getValue() instanceof String)
            .map(entry -> (String) entry.getValue())
            .toList();
    }

    public Map<String, Object> all() {
        return Map.copyOf(values);
    }

    public void freeze() {
        frozen = true;
    }
}

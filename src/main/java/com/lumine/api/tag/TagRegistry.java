package com.lumine.api.tag;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.*;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

public final class TagRegistry {

    private record Key(TagType type, ResourceLocation id) {}

    private static final Gson GSON = new GsonBuilder()
        .setPrettyPrinting()
        .create();

    private final Map<Key, TagDefinition> definitions = new LinkedHashMap<>();

    public int size() {
        return definitions.size();
    }

    private static ResourceLocation parseId(String value) {
        ResourceLocation id = ResourceLocation.tryParse(value);

        if (id == null) {
            throw new IllegalArgumentException(
                "Invalid resource location: " + value
            );
        }

        for (String segment : id.getPath().split("/", -1)) {
            if (
                segment.isEmpty() || segment.equals(".") || segment.equals("..")
            ) {
                throw new IllegalArgumentException(
                    "Invalid resource path: " + value
                );
            }
        }

        return id;
    }

    private static String normalizeEntry(String value) {
        boolean nested = value.startsWith("#");

        ResourceLocation id = parseId(nested ? value.substring(1) : value);

        return (nested ? "#" : "") + id;
    }

    public TagDefinition get(TagType type, String identifier) {
        ResourceLocation id = parseId(
            identifier.startsWith("#") ? identifier.substring(1) : identifier
        );

        return definitions.computeIfAbsent(new Key(type, id), key ->
            new TagDefinition()
        );
    }

    public void add(TagType type, String tag, String entry, boolean required) {
        get(type, tag).add(normalizeEntry(entry), required);
    }

    public void remove(
        TagType type,
        String tag,
        String entry,
        boolean required
    ) {
        get(type, tag).remove(normalizeEntry(entry), required);
    }

    public void clear(TagType type, String tag) {
        get(type, tag).clear();
    }

    public void write(Path root) throws IOException {
        for (var entry : definitions.entrySet()) {
            Key key = entry.getKey();

            ResourceLocation id = key.id();

            Path file = root
                .resolve("data")
                .resolve(id.getNamespace())
                .resolve("tags")
                .resolve(key.type().directory())
                .resolve(id.getPath() + ".json")
                .normalize();

            if (!file.startsWith(root)) {
                throw new IOException("Tag path escapes generated datapack");
            }

            Files.createDirectories(file.getParent());

            Files.writeString(
                file,
                GSON.toJson(entry.getValue().toJson()),
                StandardOpenOption.CREATE_NEW
            );
        }
    }
}

package com.lumine.content;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.lumine.forge.Lumine;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.loading.FMLPaths;

public final class LanguageGenerator {

    private static final Gson GSON = new GsonBuilder()
        .setPrettyPrinting()
        .disableHtmlEscaping()
        .create();

    private static final Map<String, Map<String, String>> LANGUAGES =
        new TreeMap<>();

    private LanguageGenerator() {}

    public static void add(ResourceLocation id, String type, String name) {
        addRaw(id.getNamespace(), id.toLanguageKey(type), name);
    }

    public static void item(ResourceLocation id, ContentProperties data) {
        add(id, "item", data.string("displayName", ""));
    }

    public static void block(ResourceLocation id, ContentProperties data) {
        add(id, "block", data.string("displayName", ""));
    }

    public static synchronized void addRaw(
        String namespace,
        String key,
        String name
    ) {
        if (name == null || name.isBlank()) {
            return;
        }

        LANGUAGES.computeIfAbsent(namespace, ignored -> new TreeMap<>()).put(
            key,
            name
        );
    }

    public static void material(ResourceLocation id, String displayName) {
        add(id, "material", displayName);
    }

    public static void fluid(ResourceLocation id, ContentProperties data) {
        String name = data.string("displayName", "");

        add(id, "fluid", name);

        if (data.bool("createBlock", true)) {
            add(id, "block", name);
        }

        if (data.bool("createBucket", true)) {
            ResourceLocation bucketId = ResourceLocation.tryBuild(
                id.getNamespace(),
                id.getPath() + "_bucket"
            );

            String bucketName = data.string(
                "bucketDisplayName",
                name.isBlank() ? "" : name + " Bucket"
            );

            add(bucketId, "item", bucketName);
        }
    }

    public static synchronized void generate() {
        Path assets = FMLPaths.GAMEDIR.get()
            .resolve("lumine")
            .resolve("assets");

        int totalAdded = 0;
        int totalUpdated = 0;

        for (var namespace : LANGUAGES.entrySet()) {
            Path directory = assets.resolve(namespace.getKey()).resolve("lang");

            Path file = directory.resolve("en_us.json");

            try {
                Files.createDirectories(directory);

                JsonObject json = readLanguage(file);

                int added = 0;
                int updated = 0;

                for (var translation : namespace.getValue().entrySet()) {
                    String key = translation.getKey();
                    String value = translation.getValue();

                    if (!json.has(key)) {
                        json.addProperty(key, value);
                        added++;
                        continue;
                    }

                    var existing = json.get(key);

                    if (
                        !existing.isJsonPrimitive() ||
                        !existing.getAsJsonPrimitive().isString() ||
                        !existing.getAsString().equals(value)
                    ) {
                        json.addProperty(key, value);
                        updated++;
                    }
                }

                if (added > 0 || updated > 0 || !Files.exists(file)) {
                    writeLanguage(file, json);
                }

                totalAdded += added;
                totalUpdated += updated;

                Lumine.LOGGER.info(
                    "[Languages] {}: {} added, {} updated, {} total",
                    namespace.getKey(),
                    added,
                    updated,
                    json.size()
                );
            } catch (IOException | JsonParseException e) {
                throw new IllegalStateException(
                    "Failed to generate language file: " + file,
                    e
                );
            }
        }

        Lumine.LOGGER.info(
            "[Languages] Generation complete: {} added, {} updated",
            totalAdded,
            totalUpdated
        );
    }

    private static JsonObject readLanguage(Path file) throws IOException {
        if (!Files.exists(file)) {
            return new JsonObject();
        }

        try (
            var reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)
        ) {
            var element = JsonParser.parseReader(reader);

            if (!element.isJsonObject()) {
                throw new IOException("Expected a JSON object in " + file);
            }

            return element.getAsJsonObject();
        }
    }

    private static void writeLanguage(
        Path file,
        JsonObject json
    ) throws IOException {
        Path temporary = Files.createTempFile(
            file.getParent(),
            "en_us-",
            ".tmp"
        );

        try {
            Files.writeString(
                temporary,
                GSON.toJson(json) + System.lineSeparator(),
                StandardCharsets.UTF_8
            );

            try {
                Files.move(
                    temporary,
                    file,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
                );
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(
                    temporary,
                    file,
                    StandardCopyOption.REPLACE_EXISTING
                );
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    public static synchronized void clear() {
        LANGUAGES.clear();
    }

    public static synchronized int size() {
        return LANGUAGES.values().stream().mapToInt(Map::size).sum();
    }
}

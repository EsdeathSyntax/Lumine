package com.lumine.content;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.resource.PathPackResources;

public final class VanillaRecipes {

    public static final String PACK_ID = "lumine_vanilla_recipes";
    private static Map<ResourceLocation, JsonObject> active = Map.of();
    private static Map<ResourceLocation, JsonObject> pending;
    private static boolean prepared;
    private static Path directory;

    private VanillaRecipes() {}

    public static void register(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) return;
        event.addRepositorySource(consumer -> {
            if (directory == null) directory = write(active);
            Path snapshot = directory;
            Pack pack = Pack.readMetaAndCreate(
                PACK_ID,
                Component.literal("Lumine Vanilla Recipes"),
                true,
                id -> new PathPackResources(id, true, snapshot),
                PackType.SERVER_DATA,
                Pack.Position.TOP,
                PackSource.BUILT_IN
            );
            if (pack == null) throw new IllegalStateException(
                "Cannot load recipe pack"
            );
            consumer.accept(pack);
        });
    }

    public static void begin() {
        if (pending != null) throw new IllegalStateException(
            "Recipe reload already active"
        );
        pending = new LinkedHashMap<>();
    }

    public static String call(String op, String[] args) {
        if (pending == null || prepared) throw new IllegalStateException(
            "Recipes require server script loading"
        );
        if (
            args.length != (op.equals("recipes.remove") ? 1 : 2)
        ) throw new IllegalArgumentException("Invalid recipe arguments");
        ResourceLocation id = ResourceLocation.tryParse(
            args[0].contains(":") ? args[0] : "lumine:" + args[0]
        );
        if (
            pending.size() >= 8192 && !pending.containsKey(id)
        ) throw new IllegalArgumentException("Too many recipes");
        JsonObject json;
        if (op.equals("recipes.remove")) {
            json = JsonParser.parseString(
                "{\"type\":\"minecraft:crafting_shapeless\",\"conditions\":[{\"type\":\"forge:false\"}],\"ingredients\":[{\"item\":\"minecraft:stick\"}],\"result\":{\"item\":\"minecraft:stick\"}}"
            ).getAsJsonObject();
        } else if (op.equals("recipes.add")) {
            if (args[1].length() > 131072) throw new IllegalArgumentException(
                "Recipe too large"
            );
            json = JsonParser.parseString(args[1]).getAsJsonObject();
            if (
                !json.has("type") ||
                !json.get("type").isJsonPrimitive() ||
                !json.getAsJsonPrimitive("type").isString()
            ) throw new IllegalArgumentException(
                "Recipe requires a serializer type"
            );
            ResourceLocation.tryParse(json.get("type").getAsString());
        } else throw new IllegalArgumentException(
            "Unknown recipe operation: " + op
        );
        pending.put(id, json);
        return id.toString();
    }

    public static void prepare() {
        directory = write(pending);
        prepared = true;
    }

    public static void commit() {
        active = Map.copyOf(pending);
        pending = null;
        prepared = false;
    }

    public static void abort() {
        if (prepared) directory = write(active);
        pending = null;
        prepared = false;
    }

    public static void clear() {
        pending = null;
        prepared = false;
        active = Map.of();
        directory = null;
    }

    private static Path write(Map<ResourceLocation, JsonObject> recipes) {
        try {
            Path root = FMLPaths.GAMEDIR.get().resolve("lumine/.generated");
            Files.createDirectories(root);
            Path output = Files.createTempDirectory(root, "vanilla-recipes-");
            output.toFile().deleteOnExit();
            Path meta = output.resolve("pack.mcmeta");
            Files.writeString(
                meta,
                "{\"pack\":{\"pack_format\":15,\"description\":\"Lumine Vanilla Recipes\"}}"
            );
            meta.toFile().deleteOnExit();
            for (var entry : recipes.entrySet()) {
                var id = entry.getKey();
                Path base = output
                    .resolve("data")
                    .resolve(id.getNamespace())
                    .resolve("recipes");
                Path file = base.resolve(id.getPath() + ".json").normalize();
                if (
                    !file.startsWith(base) || !file.startsWith(output)
                ) throw new IllegalArgumentException(
                    "Invalid recipe path: " + id
                );
                Files.createDirectories(file.getParent());
                for (
                    Path p = file.getParent();
                    !p.equals(output);
                    p = p.getParent()
                ) p.toFile().deleteOnExit();
                Files.writeString(file, entry.getValue().toString());
                file.toFile().deleteOnExit();
            }
            return output;
        } catch (IOException e) {
            throw new IllegalStateException("Cannot generate recipes", e);
        }
    }
}

package com.lumine.content;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.lumine.forge.Lumine;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.fml.loading.FMLPaths;

public final class ItemModelGenerator {

    private static final Gson GSON = new GsonBuilder()
        .setPrettyPrinting()
        .create();

    private ItemModelGenerator() {}

    public static boolean generate(ResourceLocation id) {
        return generate(
            id,
            "minecraft:item/generated",
            id.getNamespace() + ":item/" + id.getPath()
        );
    }

    public static boolean generate(
        ResourceLocation id,
        String parent,
        String texture
    ) {
        Path assets = FMLPaths.GAMEDIR.get()
            .resolve("lumine")
            .resolve("assets")
            .toAbsolutePath()
            .normalize();

        Path model = assets
            .resolve(id.getNamespace())
            .resolve("models")
            .resolve("item")
            .resolve(id.getPath() + ".json")
            .normalize();

        if (!model.startsWith(assets)) {
            throw new IllegalArgumentException(
                "Invalid item model path: " + id
            );
        }

        if (Files.exists(model)) {
            return false;
        }

        JsonObject json = new JsonObject();
        JsonObject textures = new JsonObject();

        json.addProperty("parent", parent);

        textures.addProperty("layer0", texture);

        json.add("textures", textures);

        try {
            Files.createDirectories(model.getParent());

            Files.writeString(
                model,
                GSON.toJson(json),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE
            );

            Lumine.LOGGER.info("[Assets] Generated item model: {}", id);

            return true;
        } catch (FileAlreadyExistsException e) {
            return false;
        } catch (IOException e) {
            Lumine.LOGGER.error(
                "[Assets] Failed to generate item model: {}",
                id,
                e
            );

            return false;
        }
    }
}

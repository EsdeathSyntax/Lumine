package com.lumine.compat.gtceu;

import com.google.gson.JsonObject;
import com.lumine.forge.Lumine;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.resource.PathPackResources;

public final class RuntimeRecipePack {

    public static final String PACK_ID = "lumine_generated_recipes";

    private static final Path ROOT = FMLPaths.GAMEDIR.get()
        .resolve("lumine")
        .resolve(".generated")
        .resolve("recipes")
        .toAbsolutePath()
        .normalize();

    private RuntimeRecipePack() {}

    public static void register(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.SERVER_DATA) {
            return;
        }

        try {
            initialize();
        } catch (IOException e) {
            throw new IllegalStateException(
                "Could not initialize Lumine recipe pack",
                e
            );
        }

        event.addRepositorySource(consumer -> {
            Pack pack = Pack.readMetaAndCreate(
                PACK_ID,
                Component.literal("Lumine Generated Recipes"),
                true,
                name -> new PathPackResources(name, true, ROOT),
                PackType.SERVER_DATA,
                Pack.Position.TOP,
                PackSource.BUILT_IN
            );

            if (pack == null) {
                throw new IllegalStateException(
                    "Could not load Lumine recipe pack"
                );
            }

            consumer.accept(pack);
        });
    }

    private static void initialize() throws IOException {
        Files.createDirectories(ROOT);

        Files.writeString(
            ROOT.resolve("pack.mcmeta"),
            """
            {
                "pack": {
                    "pack_format": 15,
                    "description": "Lumine Generated Recipes"
                }
            }
            """
        );
    }

    static synchronized void rebuild() {
        Map<ResourceLocation, JsonObject> recipes = new LinkedHashMap<>();

        recipes.putAll(
            RecipeRegistry.serialize(GTCEuContentRegistry.INSTANCE.recipes())
        );

        RuntimeRecipeRegistry.getRecipes().forEach((id, json) -> {
            if (recipes.putIfAbsent(id, json) != null) {
                throw new IllegalArgumentException("Duplicate recipe: " + id);
            }
        });

        write(recipes);
    }

    private static void write(Map<ResourceLocation, JsonObject> recipes) {
        try {
            initialize();

            Path data = ROOT.resolve("data");

            deleteDirectory(data);

            for (var entry : recipes.entrySet()) {
                ResourceLocation id = entry.getKey();

                Path output = data
                    .resolve(id.getNamespace())
                    .resolve("recipes")
                    .resolve(id.getPath() + ".json")
                    .normalize();

                if (!output.startsWith(data)) {
                    throw new IllegalArgumentException(
                        "Invalid recipe path: " + id
                    );
                }

                Files.createDirectories(output.getParent());

                Files.writeString(output, entry.getValue().toString());

                Lumine.LOGGER.info("[Lumine; GTCEu] Generated recipe {}", id);
            }

            Lumine.LOGGER.info(
                "[Lumine; GTCEu] Generated {} recipes",
                recipes.size()
            );
        } catch (IOException e) {
            throw new IllegalStateException(
                "Failed to write Lumine recipes",
                e
            );
        }
    }

    private static void deleteDirectory(Path directory) throws IOException {
        if (!Files.exists(directory)) {
            return;
        }

        try (var stream = Files.walk(directory)) {
            for (Path path : stream
                .sorted(Comparator.reverseOrder())
                .toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}

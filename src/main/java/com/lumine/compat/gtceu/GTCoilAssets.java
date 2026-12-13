package com.lumine.compat.gtceu;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;

final class GTCoilAssets {

    private static final Gson GSON = new Gson();
    private final GTHeatingCoils coils;
    private Path resourceZip;
    private Path dataZip;

    GTCoilAssets(GTHeatingCoils coils) {
        this.coils = coils;
    }

    void addPack(AddPackFindersEvent event) {
        PackType type = event.getPackType();
        if (coils.definitions().isEmpty()) return;

        boolean client = type == PackType.CLIENT_RESOURCES;
        if (!client && type != PackType.SERVER_DATA) return;

        event.addRepositorySource(consumer -> {
            try {
                Path zip = generate(client);
                Pack pack = Pack.readMetaAndCreate(
                    client
                        ? "lumine:gtceu_coil_assets"
                        : "lumine:gtceu_coil_data",
                    Component.literal(
                        client
                            ? "Lumine Heating Coil Assets"
                            : "Lumine Heating Coil Data"
                    ),
                    true,
                    name -> new FilePackResources(name, zip.toFile(), false),
                    type,
                    Pack.Position.BOTTOM,
                    PackSource.BUILT_IN
                );
                if (pack == null) throw new IllegalStateException(
                    "Unable to mount GTCEu coil pack"
                );
                consumer.accept(pack);
            } catch (IOException e) {
                throw new IllegalStateException(
                    "Unable to generate GTCEu coil pack",
                    e
                );
            }
        });
    }

    private static JsonObject cubeModel(String texture) {
        JsonObject model = new JsonObject();
        model.addProperty("parent", "minecraft:block/cube_all");
        model.addProperty("render_type", "minecraft:cutout_mipped");
        JsonObject textures = new JsonObject();
        textures.addProperty("all", texture);
        model.add("textures", textures);
        return model;
    }

    private static JsonObject modelRef(String model) {
        JsonObject ref = new JsonObject();
        ref.addProperty("model", model);
        return ref;
    }

    private synchronized Path generate(boolean client) throws IOException {
        Path cached = client ? resourceZip : dataZip;
        if (cached != null) return cached;

        Map<String, String> entries = new TreeMap<>();
        JsonObject lang = new JsonObject();
        JsonArray pickaxe = new JsonArray();

        for (var spec : coils.definitions()) {
            var id = spec.id();
            String path = id.getPath();
            String blockModel = id.withPrefix("block/").toString();

            if (client) {
                String base = "assets/" + id.getNamespace() + "/";
                JsonObject variants = new JsonObject();
                variants.add("active=false", modelRef(blockModel));
                variants.add("active=true", modelRef(blockModel + "_active"));
                JsonObject blockstate = new JsonObject();
                blockstate.add("variants", variants);

                entries.put(
                    base + "blockstates/" + path + ".json",
                    GSON.toJson(blockstate)
                );
                entries.put(
                    base + "models/block/" + path + ".json",
                    GSON.toJson(cubeModel(spec.texture().toString()))
                );
                entries.put(
                    base + "models/block/" + path + "_active.json",
                    GSON.toJson(cubeModel(spec.activeTexture().toString()))
                );
                JsonObject item = new JsonObject();
                item.addProperty("parent", blockModel);
                entries.put(
                    base + "models/item/" + path + ".json",
                    GSON.toJson(item)
                );
                lang.addProperty(id.toLanguageKey("block"), spec.displayName());
            } else {
                pickaxe.add(id.toString());
                String loot = """
                {"type":"minecraft:block","pools":[{
                  "rolls":1,"entries":[{"type":"minecraft:item","name":%s}],
                  "conditions":[{"condition":"minecraft:survives_explosion"}]
                }]}
                """.formatted(GSON.toJson(id.toString()));
                entries.put(
                    "data/" +
                        id.getNamespace() +
                        "/loot_tables/blocks/" +
                        path +
                        ".json",
                    loot
                );
            }
        }

        if (client) {
            entries.put("assets/lumine/lang/en_us.json", GSON.toJson(lang));
        } else {
            JsonObject tag = new JsonObject();
            tag.addProperty("replace", false);
            tag.add("values", pickaxe);
            entries.put(
                "data/minecraft/tags/blocks/mineable/pickaxe.json",
                GSON.toJson(tag)
            );
        }
        entries.put(
            "pack.mcmeta",
            """
            {"pack":{"pack_format":15,"description":"Lumine native GTCEu heating coils"}}
            """
        );

        Path output = Files.createTempFile("lumine-gtceu-coils-", ".zip");
        boolean success = false;
        try {
            try (var zip = new ZipOutputStream(Files.newOutputStream(output))) {
                for (var entry : entries.entrySet()) {
                    zip.putNextEntry(new ZipEntry(entry.getKey()));
                    zip.write(
                        entry.getValue().getBytes(StandardCharsets.UTF_8)
                    );
                    zip.closeEntry();
                }
            }
            success = true;
        } finally {
            if (!success) Files.deleteIfExists(output);
        }
        output.toFile().deleteOnExit();

        if (client) resourceZip = output;
        else dataZip = output;
        return output;
    }
}

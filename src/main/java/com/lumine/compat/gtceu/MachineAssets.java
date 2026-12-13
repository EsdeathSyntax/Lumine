package com.lumine.compat.gtceu;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.models.GTMachineModels;
import com.tterrag.registrate.providers.DataGenContext;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import net.minecraft.data.PackOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.event.AddPackFindersEvent;

final class MachineAssets {

    private static void fixOverlayTextures(
        JsonElement element,
        MultiblockDefinition spec
    ) {
        if (element.isJsonObject()) {
            JsonObject object = element.getAsJsonObject();

            for (var entry : object.entrySet()) {
                JsonElement value = entry.getValue();

                if (
                    value.isJsonPrimitive() &&
                    value.getAsJsonPrimitive().isString()
                ) {
                    ResourceLocation texture = ResourceLocation.tryParse(
                        value.getAsString()
                    );

                    if (texture == null) {
                        continue;
                    }

                    String prefix = spec.overlayModel().getPath() + "/overlay_";

                    if (
                        !texture
                            .getNamespace()
                            .equals(spec.overlayModel().getNamespace()) ||
                        !texture.getPath().startsWith(prefix)
                    ) {
                        continue;
                    }

                    String suffix = texture
                        .getPath()
                        .substring(prefix.length());

                    String face = suffix.split("_", 2)[0];

                    ResourceLocation replacement;

                    if (!spec.overlayFaces().contains(face)) {
                        replacement = MachineTextures.TRANSPARENT;
                    } else {
                        replacement = MachineTextures.resolve(texture);
                    }

                    entry.setValue(
                        new com.google.gson.JsonPrimitive(
                            replacement.toString()
                        )
                    );
                } else {
                    fixOverlayTextures(value, spec);
                }
            }
        } else if (element.isJsonArray()) {
            for (JsonElement child : element.getAsJsonArray()) {
                fixOverlayTextures(child, spec);
            }
        }
    }

    private static Path zip;

    static void addPack(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) {
            return;
        }

        event.addRepositorySource(consumer -> {
            try {
                Path path = generate();

                if (path == null) {
                    return;
                }

                Pack pack = Pack.readMetaAndCreate(
                    "lumine:gtceu_assets",
                    Component.literal("Lumine GregTech Assets"),
                    true,
                    name -> new FilePackResources(name, path.toFile(), false),
                    PackType.CLIENT_RESOURCES,
                    Pack.Position.BOTTOM,
                    PackSource.BUILT_IN
                );

                if (pack == null) {
                    throw new IllegalStateException(
                        "Cannot load generated machine assets"
                    );
                }

                consumer.accept(pack);
            } catch (IOException e) {
                throw new IllegalStateException(
                    "Cannot generate GregTech assets",
                    e
                );
            }
        });
    }

    private static synchronized Path generate() throws IOException {
        if (zip != null) {
            return zip;
        }

        var registry = GTCEuContentRegistry.INSTANCE;
        var specs = registry.machines();

        if (specs.isEmpty() && registry.types().isEmpty()) {
            return null;
        }

        Path dir = Files.createTempDirectory("lumine-gtceu-assets-");

        dir.toFile().deleteOnExit();

        Map<String, String> json = new TreeMap<>();

        var provider = new MachineAssetProvider(
            GTCEuPlugin.REGISTRATE,
            new PackOutput(dir),
            (id, value) -> {
                String path = id.getPath();

                if (!path.endsWith(".json")) {
                    path += ".json";
                }

                json.put(
                    "assets/" + id.getNamespace() + "/" + path,
                    value.toString()
                );
            }
        );

        JsonObject lang = new JsonObject();

        for (var spec : specs) {
            MachineDefinition def = GTRegistries.MACHINES.get(spec.id());

            if (def == null) {
                throw new IllegalStateException(
                    "Missing registered machine " + spec.id()
                );
            }

            var context = new DataGenContext<Block, Block>(
                def::getBlock,
                def.getName(),
                def.getId()
            );

            var initializer = GTMachineModels.createWorkableCasingMachineModel(
                spec.casingModel(),
                spec.overlayModel()
            );

            GTMachineModels.createMachineModel(initializer).accept(
                context,
                provider
            );

            JsonObject item = new JsonObject();

            item.addProperty(
                "parent",
                spec.id().withPrefix("block/machine/").toString()
            );

            json.put(
                "assets/" +
                    spec.id().getNamespace() +
                    "/models/item/" +
                    spec.id().getPath() +
                    ".json",
                item.toString()
            );

            lang.addProperty(def.getDescriptionId(), spec.name());
        }

        for (var type : registry.types()) {
            lang.addProperty(
                type.id().toLanguageKey(),
                Fields.str(type.options(), "displayName", type.id().getPath())
            );
        }

        provider.generateAssets();
        for (var spec : specs) {
            String modelPath =
                "assets/" +
                spec.id().getNamespace() +
                "/models/block/machine/" +
                spec.id().getPath();

            for (var entry : json.entrySet()) {
                String path = entry.getKey();

                if (
                    !path.equals(modelPath + ".json") &&
                    !path.startsWith(modelPath + "/") &&
                    !path.startsWith(modelPath + "_")
                ) {
                    continue;
                }

                JsonElement model = JsonParser.parseString(entry.getValue());

                fixOverlayTextures(model, spec);

                entry.setValue(model.toString());
            }
        }

        json.put("assets/lumine/lang/en_us.json", lang.toString());

        json.put(
            "pack.mcmeta",
            """
            {
                "pack": {
                    "pack_format": 15,
                    "description": "Lumine generated GregTech assets"
                }
            }
            """
        );

        Path output = dir.resolve("gtceu-assets.zip");

        try (var stream = new ZipOutputStream(Files.newOutputStream(output))) {
            for (var entry : json.entrySet()) {
                stream.putNextEntry(new ZipEntry(entry.getKey()));

                stream.write(entry.getValue().getBytes(StandardCharsets.UTF_8));

                stream.closeEntry();
            }
        }

        output.toFile().deleteOnExit();

        zip = output;

        return zip;
    }
}

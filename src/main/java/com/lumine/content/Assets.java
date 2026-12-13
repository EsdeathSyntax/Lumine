package com.lumine.content;

import com.lumine.forge.Lumine;
import java.io.IOException;
import java.nio.file.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.resource.PathPackResources;

public final class Assets {

    private static final String PACK_ID = "lumine_assets";

    private Assets() {}

    public static Path root() {
        return FMLPaths.GAMEDIR.get()
            .resolve("lumine")
            .toAbsolutePath()
            .normalize();
    }

    public static void register(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) {
            return;
        }

        Path root = root();

        try {
            Files.createDirectories(root.resolve("assets"));

            Path metadata = root.resolve("pack.mcmeta");

            if (Files.notExists(metadata)) {
                Files.writeString(
                    metadata,
                    """
                    {
                        "pack": {
                            "pack_format": 15,
                            "description": "Lumine External Assets"
                        }
                    }
                    """,
                    StandardOpenOption.CREATE_NEW,
                    StandardOpenOption.WRITE
                );
            }
        } catch (IOException e) {
            Lumine.LOGGER.error(
                "[Assets] Failed to initialize resource pack",
                e
            );

            return;
        }

        event.addRepositorySource(consumer -> {
            LanguageGenerator.generate();
            Pack pack = Pack.readMetaAndCreate(
                PACK_ID,
                Component.literal("Lumine Assets"),
                true,
                id -> new PathPackResources(id, true, root),
                PackType.CLIENT_RESOURCES,
                Pack.Position.TOP,
                PackSource.BUILT_IN
            );

            if (pack == null) {
                Lumine.LOGGER.error(
                    "[Assets] Failed to create resource pack: {}",
                    root
                );

                return;
            }

            consumer.accept(pack);

            Lumine.LOGGER.info(
                "[Assets] Mounted external resource pack: {}",
                root
            );
        });
    }
}

package com.lumine.compat.gtceu;

import com.google.gson.JsonElement;
import com.gregtechceu.gtceu.api.registry.registrate.provider.GTBlockstateProvider;
import com.tterrag.registrate.AbstractRegistrate;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.client.model.generators.ModelBuilder;
import net.minecraftforge.client.model.generators.ModelProvider;
import net.minecraftforge.common.data.ExistingFileHelper;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.loading.FMLPaths;

public final class MachineAssetProvider extends GTBlockstateProvider {

    private final BiConsumer<ResourceLocation, JsonElement> consumer;

    public MachineAssetProvider(
        AbstractRegistrate<?> registrate,
        PackOutput output,
        BiConsumer<ResourceLocation, JsonElement> consumer
    ) {
        super(registrate, output, createFileHelper());

        this.consumer = consumer;
    }

    private static ExistingFileHelper createFileHelper() {
        Set<String> mods = new HashSet<>();

        ModList.get()
            .getMods()
            .forEach(mod -> {
                mods.add(mod.getModId());
            });

        List<Path> packs = new ArrayList<>();

        Path lumineRoot = FMLPaths.GAMEDIR.get()
            .resolve("lumine")
            .toAbsolutePath()
            .normalize();

        if (Files.isDirectory(lumineRoot.resolve("assets"))) {
            packs.add(lumineRoot);
        }

        return new ExistingFileHelper(packs, mods, true, null, null);
    }

    @Override
    protected void registerStatesAndModels() {}

    public void generateAssets() {
        exportModels(models());
        exportModels(itemModels());

        registeredBlocks.forEach((block, state) -> {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);

            ResourceLocation location = id
                .withPrefix("blockstates/")
                .withSuffix(".json");

            consumer.accept(location, state.toJson());
        });

        models().generatedModels.clear();
        itemModels().generatedModels.clear();
        registeredBlocks.clear();
    }

    private <T extends ModelBuilder<T>> void exportModels(
        ModelProvider<T> provider
    ) {
        for (T model : provider.generatedModels.values()) {
            ResourceLocation location = model
                .getLocation()
                .withPrefix("models/")
                .withSuffix(".json");

            consumer.accept(location, model.toJson());
        }
    }
}

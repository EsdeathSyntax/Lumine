package com.lumine.compat.gtceu;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.block.SimpleCoilType;
import com.gregtechceu.gtceu.api.block.property.GTBlockStateProperties;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.common.block.CoilBlock;
import com.gregtechceu.gtceu.common.data.GTMaterials;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.ForgeRegistries.Keys;
import net.minecraftforge.registries.RegisterEvent;

final class GTHeatingCoils {

    private static final int MAX_COILS = 4096;
    private static final Set<String> OPTIONS = Set.of(
        "displayName",
        "temperature",
        "level",
        "energyDiscount",
        "tier",
        "coilMaterial",
        "texture",
        "activeTexture",
        "hardness",
        "resistance",
        "lightLevel",
        "activeLightLevel"
    );

    record Definition(
        ResourceLocation id,
        String displayName,
        int temperature,
        int level,
        int energyDiscount,
        int tier,
        ResourceLocation material,
        ResourceLocation texture,
        ResourceLocation activeTexture,
        float hardness,
        float resistance,
        int lightLevel,
        int activeLightLevel
    ) {}

    private final Map<ResourceLocation, Definition> definitions =
        new LinkedHashMap<>();
    private final Map<ResourceLocation, CoilBlock> blocks =
        new LinkedHashMap<>();
    private final Map<ResourceLocation, BlockItem> items =
        new LinkedHashMap<>();
    private boolean frozen;

    GTHeatingCoils(IEventBus bus) {
        bus.addListener(EventPriority.LOWEST, this::register);
        bus.addListener(this::populateTab);
        GTCoilAssets assets = new GTCoilAssets(this);
        bus.addListener(assets::addPack);
    }

    synchronized String add(String name, String json) {
        if (frozen) {
            throw new IllegalStateException("GTCEu heating coils are frozen");
        }
        ResourceLocation id = Fields.ownId(name);
        if (definitions.containsKey(id) || definitions.size() >= MAX_COILS) {
            throw new IllegalArgumentException(
                "Duplicate or excessive heating coil: " + id
            );
        }
        if (json.length() > 16384) {
            throw new IllegalArgumentException(
                "Heating coil definition too large: " + id
            );
        }

        JsonObject o = JsonParser.parseString(json).getAsJsonObject();
        for (String key : o.keySet()) {
            if (!OPTIONS.contains(key)) {
                throw new IllegalArgumentException(
                    "Unknown heating coil option: " + key
                );
            }
        }
        if (!o.has("temperature")) {
            throw new IllegalArgumentException(
                "Missing heating coil temperature: " + id
            );
        }

        String displayName = Fields.str(o, "displayName", title(id.getPath()));
        if (displayName.isBlank() || displayName.length() > 256) {
            throw new IllegalArgumentException(
                "Invalid heating coil display name: " + id
            );
        }

        ResourceLocation texture = Fields.id(
            Fields.str(o, "texture", id.withPrefix("block/").toString())
        );
        ResourceLocation activeTexture = Fields.id(
            Fields.str(o, "activeTexture", texture.toString())
        );

        ResourceLocation material = null;
        if (o.has("coilMaterial")) {
            String value = Fields.str(o, "coilMaterial", null);
            material = Fields.id(
                value.contains(":") ? value : "gtceu:" + value
            );
        }

        int light = Fields.integer(o, "lightLevel", 0, 0, 15);
        Definition definition = new Definition(
            id,
            displayName,
            Fields.integer(o, "temperature", 0, 1, 1_000_000),
            Fields.integer(o, "level", 1, 1, Integer.MAX_VALUE / 128),
            Fields.integer(o, "energyDiscount", 1, 1, Integer.MAX_VALUE / 8),
            Fields.integer(o, "tier", 0, 0, Integer.MAX_VALUE),
            material,
            texture,
            activeTexture,
            decimal(o, "hardness", 5.0f),
            decimal(o, "resistance", 6.0f),
            light,
            Fields.integer(o, "activeLightLevel", light, 0, 15)
        );

        definitions.put(id, definition);
        return id.toString();
    }

    private static String title(String path) {
        StringBuilder out = new StringBuilder();
        for (String word : path.split("_")) {
            if (word.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(word.charAt(0))).append(
                word.substring(1)
            );
        }
        return out.toString();
    }

    private static float decimal(JsonObject o, String key, float fallback) {
        if (!o.has(key)) return fallback;
        var value = o.get(key);
        if (
            !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()
        ) {
            throw new IllegalArgumentException("Expected number: " + key);
        }
        float number = value.getAsFloat();
        if (!Float.isFinite(number) || number < 0) {
            throw new IllegalArgumentException(
                "Expected nonnegative finite number: " + key
            );
        }
        return number;
    }

    synchronized List<Definition> definitions() {
        return List.copyOf(definitions.values());
    }

    private static Material resolveMaterial(Definition definition) {
        if (definition.material() == null) return GTMaterials.NULL;

        ResourceLocation id = definition.material();
        Material material = GTCEuAPI.materialManager.getMaterial(id.toString());
        if (material == null || !id.equals(material.getResourceLocation())) {
            throw new IllegalArgumentException(
                "Unknown coil material " + id + " for " + definition.id()
            );
        }
        return material;
    }

    private synchronized void register(RegisterEvent event) {
        if (event.getRegistryKey().equals(Keys.BLOCKS)) {
            frozen = true;
            event.register(Keys.BLOCKS, helper -> {
                for (Definition spec : definitions.values()) {
                    if (ForgeRegistries.BLOCKS.containsKey(spec.id())) {
                        throw new IllegalArgumentException(
                            "Heating coil block ID already registered: " +
                                spec.id() +
                                "; remove its Registry.block definition"
                        );
                    }

                    Material material = resolveMaterial(spec);
                    String coilName = spec.id().toString();
                    if (
                        GTCEuAPI.HEATING_COILS.keySet()
                            .stream()
                            .anyMatch(coil -> coilName.equals(coil.getName()))
                    ) {
                        throw new IllegalArgumentException(
                            "Duplicate GTCEu coil name: " + coilName
                        );
                    }

                    var type = new SimpleCoilType(
                        coilName,
                        spec.temperature(),
                        spec.level(),
                        spec.energyDiscount(),
                        spec.tier(),
                        () -> material,
                        spec.texture()
                    );
                    var properties = BlockBehaviour.Properties.of()
                        .mapColor(MapColor.METAL)
                        .strength(spec.hardness(), spec.resistance())
                        .sound(SoundType.METAL)
                        .requiresCorrectToolForDrops()
                        .isValidSpawn((state, level, pos, entity) -> false)
                        .lightLevel(state ->
                            state.getValue(GTBlockStateProperties.ACTIVE)
                                ? spec.activeLightLevel()
                                : spec.lightLevel()
                        );

                    var block = new CoilBlock(properties, type);
                    helper.register(spec.id(), block);
                    blocks.put(spec.id(), block);

                    GTCEuAPI.HEATING_COILS.put(type, () -> block);
                }
            });
        } else if (event.getRegistryKey().equals(Keys.ITEMS)) {
            event.register(Keys.ITEMS, helper -> {
                for (Definition spec : definitions.values()) {
                    CoilBlock block = blocks.get(spec.id());
                    if (block == null) {
                        throw new IllegalStateException(
                            "Missing registered heating coil: " + spec.id()
                        );
                    }
                    if (ForgeRegistries.ITEMS.containsKey(spec.id())) {
                        throw new IllegalArgumentException(
                            "Heating coil item ID already registered: " +
                                spec.id()
                        );
                    }
                    var item = new BlockItem(block, new Item.Properties());
                    helper.register(spec.id(), item);
                    items.put(spec.id(), item);
                }
            });
        }
    }

    private synchronized void populateTab(
        BuildCreativeModeTabContentsEvent event
    ) {
        if (event.getTabKey().equals(CreativeModeTabs.BUILDING_BLOCKS)) {
            items.values().forEach(item -> event.accept(item));
        }
    }
}

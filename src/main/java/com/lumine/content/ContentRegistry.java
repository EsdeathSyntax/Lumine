package com.lumine.content;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraftforge.event.BuildCreativeModeTabContentsEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.ForgeRegistries.Keys;
import net.minecraftforge.registries.RegisterEvent;

public final class ContentRegistry {

    private static final int MAX_CONTENT = 4096;

    public record Definition(
        String kind,
        ResourceLocation id,
        ContentProperties properties
    ) {}

    private final Map<ResourceLocation, Definition> items =
        new LinkedHashMap<>();

    private final Map<ResourceLocation, Definition> blocks =
        new LinkedHashMap<>();

    private final Map<ResourceLocation, Definition> fluids =
        new LinkedHashMap<>();

    private final Map<ResourceLocation, Block> registeredBlocks =
        new LinkedHashMap<>();

    private final Map<ResourceLocation, Item> registeredItems =
        new LinkedHashMap<>();

    private final Map<ResourceLocation, FluidContent> registeredFluids =
        new LinkedHashMap<>();

    private boolean frozen;

    private Map<ResourceLocation, Definition> definitions(String kind) {
        return switch (kind) {
            case "item" -> items;
            case "block" -> blocks;
            case "fluid" -> fluids;
            default -> throw new IllegalArgumentException(
                "Unknown content type: " + kind
            );
        };
    }

    public Definition begin(String kind, String name) {
        if (frozen) {
            throw new IllegalStateException("Content registry is frozen");
        }

        ResourceLocation id = ResourceLocation.tryParse(
            name.contains(":") ? name : "lumine:" + name
        );

        if (id == null || id.getPath().isEmpty()) {
            throw new IllegalArgumentException("Invalid content ID: " + name);
        }

        Map<ResourceLocation, Definition> definitions = definitions(kind);

        if (definitions.size() >= MAX_CONTENT) {
            throw new IllegalStateException(
                "Content registration limit reached"
            );
        }

        if (definitions.containsKey(id)) {
            throw new IllegalArgumentException("Duplicate " + kind + ": " + id);
        }

        return new Definition(kind, id, new ContentProperties());
    }

    public void finish(Definition definition) {
        if (frozen) {
            throw new IllegalStateException("Content registry is frozen");
        }

        definition.properties().freeze();

        if (
            definitions(definition.kind()).putIfAbsent(
                definition.id(),
                definition
            ) != null
        ) {
            throw new IllegalArgumentException(
                "Duplicate content: " + definition.id()
            );
        }
    }

    public void freeze() {
        if (frozen) return;

        for (Definition definition : blocks.values()) {
            if (
                definition.properties().bool("createItem", true) &&
                items.containsKey(definition.id())
            ) {
                throw new IllegalArgumentException(
                    "Block item conflicts with item: " + definition.id()
                );
            }
        }

        for (Definition definition : fluids.values()) {
            FluidContent fluid = new FluidContent(
                definition.id(),
                definition.properties()
            );

            if (fluid.hasBlock() && blocks.containsKey(definition.id())) {
                throw new IllegalArgumentException(
                    "Fluid block conflicts with block: " + definition.id()
                );
            }

            if (fluid.hasBucket()) {
                ResourceLocation bucketId = fluid.bucketId();

                if (
                    items.containsKey(bucketId) ||
                    (blocks.containsKey(bucketId) &&
                        blocks
                            .get(bucketId)
                            .properties()
                            .bool("createItem", true))
                ) {
                    throw new IllegalArgumentException(
                        "Fluid bucket conflicts with item: " + bucketId
                    );
                }
            }

            registeredFluids.put(definition.id(), fluid);
        }

        for (FluidContent fluid : registeredFluids.values()) {
            if (registeredFluids.containsKey(fluid.flowingId())) {
                throw new IllegalArgumentException(
                    "Flowing fluid ID conflict: " + fluid.flowingId()
                );
            }
        }

        frozen = true;
    }

    public void register(RegisterEvent event) {
        if (!frozen) {
            throw new IllegalStateException(
                "Content registry has not been frozen"
            );
        }

        if (event.getRegistryKey().equals(Keys.BLOCKS)) {
            event.register(Keys.BLOCKS, helper -> {
                for (Definition definition : blocks.values()) {
                    Block block = BlockContent.create(definition.properties());

                    helper.register(definition.id(), block);
                    registeredBlocks.put(definition.id(), block);
                }
            });
        }

        if (event.getRegistryKey().equals(Keys.ITEMS)) {
            event.register(Keys.ITEMS, helper -> {
                for (Definition definition : items.values()) {
                    ResourceLocation id = definition.id();

                    Item item = ItemContent.create(id, definition.properties());

                    helper.register(id, item);
                    registeredItems.put(id, item);
                }

                for (Definition definition : blocks.values()) {
                    if (!definition.properties().bool("createItem", true)) {
                        continue;
                    }

                    Block block = registeredBlocks.get(definition.id());

                    if (block == null) {
                        throw new IllegalStateException(
                            "Block not registered: " + definition.id()
                        );
                    }

                    BlockItem item = new BlockItem(
                        block,
                        new Item.Properties()
                    );

                    helper.register(definition.id(), item);
                    registeredItems.put(definition.id(), item);
                }
            });
        }

        for (FluidContent fluid : registeredFluids.values()) {
            fluid.register(event);
        }
    }

    public void populateCreativeTabs(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.BUILDING_BLOCKS)) {
            for (Item item : registeredItems.values()) {
                if (item instanceof BlockItem) {
                    event.accept(item);
                }
            }
        }

        if (event.getTabKey().equals(CreativeModeTabs.INGREDIENTS)) {
            for (Item item : registeredItems.values()) {
                if (!(item instanceof BlockItem)) {
                    event.accept(item);
                }
            }

            for (FluidContent fluid : registeredFluids.values()) {
                if (!fluid.hasBucket()) {
                    continue;
                }

                Item bucket = ForgeRegistries.ITEMS.getValue(fluid.bucketId());

                if (bucket != null) {
                    event.accept(bucket);
                }
            }
        }
    }

    public Map<ResourceLocation, Item> getRegisteredItems() {
        return Map.copyOf(registeredItems);
    }

    public Map<ResourceLocation, Block> getRegisteredBlocks() {
        return Map.copyOf(registeredBlocks);
    }

    public Map<ResourceLocation, Definition> getItems() {
        return Map.copyOf(items);
    }

    public Map<ResourceLocation, Definition> getBlocks() {
        return Map.copyOf(blocks);
    }

    public Map<ResourceLocation, Definition> getFluids() {
        return Map.copyOf(fluids);
    }
}

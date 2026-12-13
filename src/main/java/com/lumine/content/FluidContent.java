package com.lumine.content;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.MapColor;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.fluids.FluidType;
import net.minecraftforge.fluids.ForgeFlowingFluid;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegisterEvent;
import net.minecraftforge.registries.RegistryObject;

public final class FluidContent {

    private final ResourceLocation id;
    private final ResourceLocation flowingId;
    private final ResourceLocation bucketId;

    private final ContentProperties data;

    private FluidType type;
    private ForgeFlowingFluid.Source source;
    private ForgeFlowingFluid.Flowing flowing;
    private LiquidBlock block;
    private BucketItem bucket;

    public FluidContent(ResourceLocation id, ContentProperties data) {
        this.id = id;
        this.data = data;

        this.flowingId = ResourceLocation.tryBuild(
            id.getNamespace(),
            "flowing_" + id.getPath()
        );

        this.bucketId = ResourceLocation.tryBuild(
            id.getNamespace(),
            id.getPath() + "_bucket"
        );
    }

    public ResourceLocation flowingId() {
        return flowingId;
    }

    public ResourceLocation bucketId() {
        return bucketId;
    }

    public boolean hasBlock() {
        return data.bool("createBlock", true);
    }

    public boolean hasBucket() {
        return data.bool("createBucket", true);
    }

    private void generateBucketModel() {
        Path path = FMLPaths.GAMEDIR.get()
            .resolve("lumine")
            .resolve("assets")
            .resolve(bucketId.getNamespace())
            .resolve("models")
            .resolve("item")
            .resolve(bucketId.getPath() + ".json");

        if (Files.exists(path)) {
            return;
        }

        JsonObject model = new JsonObject();

        model.addProperty("parent", "forge:item/bucket");
        model.addProperty("loader", "forge:fluid_container");
        model.addProperty("fluid", id.toString());
        model.addProperty("apply_fluid_tint", true);

        try {
            Files.createDirectories(path.getParent());
            Files.writeString(path, model.toString());
        } catch (IOException exception) {
            throw new IllegalStateException(
                "Failed to generate bucket model: " + bucketId,
                exception
            );
        }
    }

    private FluidType createType() {
        FluidType.Properties properties = FluidType.Properties.create()
            .descriptionId(id.toLanguageKey("fluid"))
            .density(data.integer("density", 1000))
            .viscosity(data.integer("viscosity", 1000))
            .temperature(data.integer("temperature", 300))
            .lightLevel(data.integer("lightLevel", 0))
            .canSwim(data.bool("canSwim", true))
            .canDrown(data.bool("canDrown", true))
            .canPushEntity(data.bool("canPushEntity", true))
            .canConvertToSource(data.bool("infinite", false));

        ResourceLocation stillTexture = ResourceLocation.tryParse(
            data.string("stillTexture", "minecraft:block/water_still")
        );

        ResourceLocation flowingTexture = ResourceLocation.tryParse(
            data.string("flowingTexture", "minecraft:block/water_flow")
        );

        ResourceLocation overlayTexture = ResourceLocation.tryParse(
            data.string("overlayTexture", "minecraft:block/water_overlay")
        );

        int tint = (int) (long) data.decimalDouble("color", 0xFFFFFFFFL);

        return new FluidType(properties) {
            @Override
            public void initializeClient(
                Consumer<IClientFluidTypeExtensions> consumer
            ) {
                consumer.accept(
                    new IClientFluidTypeExtensions() {
                        @Override
                        public ResourceLocation getStillTexture() {
                            return stillTexture;
                        }

                        @Override
                        public ResourceLocation getFlowingTexture() {
                            return flowingTexture;
                        }

                        @Override
                        public ResourceLocation getOverlayTexture() {
                            return overlayTexture;
                        }

                        @Override
                        public int getTintColor() {
                            return tint;
                        }
                    }
                );
            }
        };
    }

    private ForgeFlowingFluid.Properties createProperties() {
        ForgeFlowingFluid.Properties properties =
            new ForgeFlowingFluid.Properties(
                () -> type,
                () -> source,
                () -> flowing
            )
                .tickRate(data.integer("tickRate", 5))
                .levelDecreasePerBlock(data.integer("flowSpeed", 1))
                .slopeFindDistance(data.integer("slopeFindDistance", 4))
                .explosionResistance(data.decimal("resistance", 100));

        if (hasBlock()) {
            properties.block(() -> block);
        }

        if (hasBucket()) {
            properties.bucket(() -> bucket);
        }

        return properties;
    }

    public void register(RegisterEvent event) {
        if (event.getRegistryKey().equals(ForgeRegistries.Keys.FLUID_TYPES)) {
            event.register(ForgeRegistries.Keys.FLUID_TYPES, helper -> {
                type = createType();
                helper.register(id, type);
            });
        }

        if (event.getRegistryKey().equals(ForgeRegistries.Keys.FLUIDS)) {
            event.register(ForgeRegistries.Keys.FLUIDS, helper -> {
                source = new ForgeFlowingFluid.Source(createProperties());

                flowing = new ForgeFlowingFluid.Flowing(createProperties());

                helper.register(id, source);
                helper.register(flowingId, flowing);
            });
        }

        if (
            hasBlock() &&
            event.getRegistryKey().equals(ForgeRegistries.Keys.BLOCKS)
        ) {
            event.register(ForgeRegistries.Keys.BLOCKS, helper -> {
                int light = Math.max(
                    0,
                    Math.min(15, data.integer("lightLevel", 0))
                );

                block = new LiquidBlock(
                    () -> source,
                    BlockBehaviour.Properties.of()
                        .mapColor(MapColor.WATER)
                        .noCollission()
                        .strength(100.0f)
                        .noLootTable()
                        .liquid()
                        .lightLevel(state -> light)
                ) {
                    @Override
                    public ItemStack pickupBlock(
                        LevelAccessor level,
                        BlockPos pos,
                        BlockState state
                    ) {
                        if (!hasBucket() || bucket == null) {
                            return ItemStack.EMPTY;
                        }

                        if (!state.getFluidState().isSource()) {
                            return ItemStack.EMPTY;
                        }

                        if (
                            !level.setBlock(
                                pos,
                                Blocks.AIR.defaultBlockState(),
                                11
                            )
                        ) {
                            return ItemStack.EMPTY;
                        }

                        return new ItemStack(bucket);
                    }
                };

                helper.register(id, block);
            });
        }

        if (
            hasBucket() &&
            event.getRegistryKey().equals(ForgeRegistries.Keys.ITEMS)
        ) {
            event.register(ForgeRegistries.Keys.ITEMS, helper -> {
                bucket = new BucketItem(
                    () -> source,
                    new Item.Properties()
                        .stacksTo(1)
                        .craftRemainder(Items.BUCKET)
                );

                helper.register(bucketId, bucket);

                generateBucketModel();
            });
        }
    }
}

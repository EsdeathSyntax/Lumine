package com.lumine.forge.client;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BucketItem;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.fluids.FluidUtil;
import net.minecraftforge.registries.ForgeRegistries;

public final class FluidBucketColors {

    private FluidBucketColors() {}

    public static void register(RegisterColorHandlersEvent.Item event) {
        for (var entry : ForgeRegistries.ITEMS.getEntries()) {
            ResourceLocation id = entry.getKey().location();

            if (!id.getNamespace().equals("lumine")) {
                continue;
            }

            if (!(entry.getValue() instanceof BucketItem bucket)) {
                continue;
            }

            event.register((stack, tintIndex) -> {
                if (tintIndex != 1) {
                    return -1;
                }

                return FluidUtil.getFluidContained(stack)
                    .filter(fluid -> !fluid.isEmpty())
                    .map(fluid ->
                        IClientFluidTypeExtensions.of(
                            fluid.getFluid()
                        ).getTintColor(fluid)
                    )
                    .orElse(-1);
            }, bucket);
        }
    }
}

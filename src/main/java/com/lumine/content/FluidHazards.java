package com.lumine.content;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

public final class FluidHazards {

    public record Hazard(
        float damage,
        int interval,
        boolean held,
        boolean inventory
    ) {
        public Hazard {
            if (!Float.isFinite(damage) || damage <= 0) {
                throw new IllegalArgumentException("Invalid hazard damage");
            }

            if (interval < 1) {
                throw new IllegalArgumentException("Invalid hazard interval");
            }
        }
    }

    private static final Map<ResourceLocation, Hazard> HAZARDS =
        new HashMap<>();

    public static void register(ResourceLocation fluid, Hazard hazard) {
        HAZARDS.put(fluid, hazard);
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }

        if (
            HAZARDS.isEmpty() ||
            player.isCreative() ||
            player.isSpectator() ||
            !player.isAlive()
        ) {
            return;
        }

        Map<ResourceLocation, Hazard> exposed = new HashMap<>();

        inspect(player.getMainHandItem(), true, exposed);
        inspect(player.getOffhandItem(), true, exposed);

        for (ItemStack stack : player.getInventory().items) {
            inspect(stack, false, exposed);
        }

        for (Hazard hazard : exposed.values()) {
            if (player.tickCount % hazard.interval() != 0) {
                continue;
            }

            player.hurt(player.damageSources().magic(), hazard.damage());
        }
    }

    private static void inspect(
        ItemStack stack,
        boolean held,
        Map<ResourceLocation, Hazard> exposed
    ) {
        if (stack.isEmpty()) {
            return;
        }

        stack
            .getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM)
            .ifPresent(handler -> {
                for (int tank = 0; tank < handler.getTanks(); tank++) {
                    var fluid = handler.getFluidInTank(tank);

                    if (fluid.isEmpty()) {
                        continue;
                    }

                    ResourceLocation id = ForgeRegistries.FLUIDS.getKey(
                        fluid.getFluid()
                    );

                    Hazard hazard = HAZARDS.get(id);

                    if (hazard == null) {
                        continue;
                    }

                    if (hazard.inventory() || (held && hazard.held())) {
                        exposed.put(id, hazard);
                    }
                }
            });
    }
}

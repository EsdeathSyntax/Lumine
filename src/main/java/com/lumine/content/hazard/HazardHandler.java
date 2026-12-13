package com.lumine.content.hazard;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.registries.ForgeRegistries;

public final class HazardHandler {

    private HazardHandler() {}

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }

        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }

        if (!player.isAlive() || player.isCreative() || player.isSpectator()) {
            return;
        }

        List<HazardDefinition> due = new ArrayList<>();

        boolean inspectInventory = false;
        boolean inspectFluids = false;
        boolean inspectContact = false;

        for (HazardDefinition hazard : HazardRegistry.getAll()) {
            if (player.tickCount % hazard.interval() != 0) {
                continue;
            }

            due.add(hazard);

            inspectInventory |= hazard.inventory();

            inspectFluids |=
                hazard.type() == HazardDefinition.Type.FLUID &&
                (hazard.held() || hazard.inventory());

            inspectContact |=
                hazard.type() == HazardDefinition.Type.FLUID &&
                hazard.contact();
        }

        if (due.isEmpty()) {
            return;
        }

        List<Exposure> exposures = new ArrayList<>();

        inspectStack(player.getMainHandItem(), true, inspectFluids, exposures);

        inspectStack(player.getOffhandItem(), true, inspectFluids, exposures);

        if (inspectInventory) {
            for (
                int slot = 0;
                slot < player.getInventory().getContainerSize();
                slot++
            ) {
                inspectStack(
                    player.getInventory().getItem(slot),
                    false,
                    inspectFluids,
                    exposures
                );
            }
        }

        List<FluidState> contact = inspectContact
            ? getContactFluids(player)
            : List.of();

        for (HazardDefinition hazard : due) {
            if (!isExposed(hazard, exposures, contact)) {
                continue;
            }

            if (isProtected(player, hazard)) {
                continue;
            }

            damage(player, hazard);
        }
    }

    private record Exposure(ItemStack item, FluidStack fluid, boolean held) {}

    private static void inspectStack(
        ItemStack stack,
        boolean held,
        boolean inspectFluids,
        List<Exposure> exposures
    ) {
        if (stack.isEmpty()) {
            return;
        }

        exposures.add(new Exposure(stack, FluidStack.EMPTY, held));

        if (!inspectFluids) {
            return;
        }

        stack
            .getCapability(ForgeCapabilities.FLUID_HANDLER_ITEM)
            .ifPresent(handler -> {
                for (int tank = 0; tank < handler.getTanks(); tank++) {
                    FluidStack fluid = handler.getFluidInTank(tank);

                    if (!fluid.isEmpty()) {
                        exposures.add(new Exposure(stack, fluid, held));
                    }
                }
            });
    }

    private static boolean isExposed(
        HazardDefinition hazard,
        List<Exposure> exposures,
        List<FluidState> contact
    ) {
        for (Exposure exposure : exposures) {
            boolean allowed =
                hazard.inventory() || (hazard.held() && exposure.held());

            if (!allowed) {
                continue;
            }

            if (hazard.type() == HazardDefinition.Type.ITEM) {
                if (matchesItem(hazard, exposure.item())) {
                    return true;
                }
            } else {
                if (matchesFluid(hazard, exposure.fluid())) {
                    return true;
                }
            }
        }

        if (hazard.type() == HazardDefinition.Type.FLUID && hazard.contact()) {
            for (FluidState state : contact) {
                if (matchesFluidState(hazard, state)) {
                    return true;
                }
            }
        }

        return false;
    }

    private static boolean matchesItem(
        HazardDefinition hazard,
        ItemStack stack
    ) {
        if (stack.isEmpty()) {
            return false;
        }

        if (hazard.tag()) {
            return stack.is(TagKey.create(Registries.ITEM, hazard.id()));
        }

        return hazard
            .id()
            .equals(ForgeRegistries.ITEMS.getKey(stack.getItem()));
    }

    private static boolean matchesFluid(
        HazardDefinition hazard,
        FluidStack stack
    ) {
        if (stack.isEmpty()) {
            return false;
        }

        if (hazard.tag()) {
            return stack
                .getFluid()
                .is(TagKey.create(Registries.FLUID, hazard.id()));
        }

        var registered = ForgeRegistries.FLUIDS.getValue(hazard.id());

        return registered != null && stack.getFluid().isSame(registered);
    }

    private static boolean matchesFluidState(
        HazardDefinition hazard,
        FluidState state
    ) {
        if (state.isEmpty()) {
            return false;
        }

        if (hazard.tag()) {
            return state.is(TagKey.create(Registries.FLUID, hazard.id()));
        }

        var registered = ForgeRegistries.FLUIDS.getValue(hazard.id());

        return registered != null && state.getType().isSame(registered);
    }

    private static List<FluidState> getContactFluids(ServerPlayer player) {
        List<FluidState> result = new ArrayList<>();

        AABB box = player.getBoundingBox().deflate(0.001);

        BlockPos min = BlockPos.containing(box.minX, box.minY, box.minZ);

        BlockPos max = BlockPos.containing(box.maxX, box.maxY, box.maxZ);

        for (BlockPos pos : BlockPos.betweenClosed(min, max)) {
            if (!player.level().hasChunkAt(pos)) {
                continue;
            }

            FluidState state = player.level().getFluidState(pos);

            if (state.isEmpty()) {
                continue;
            }

            double surface = pos.getY() + state.getHeight(player.level(), pos);

            if (surface > box.minY) {
                result.add(state);
            }
        }

        return result;
    }

    private static boolean isProtected(
        ServerPlayer player,
        HazardDefinition hazard
    ) {
        if (hazard.protectionTag() == null) {
            return false;
        }

        var tag = TagKey.create(Registries.ITEM, hazard.protectionTag());

        int pieces = 0;

        for (ItemStack armor : player.getArmorSlots()) {
            if (armor.is(tag)) {
                pieces++;
            }
        }

        return pieces >= hazard.protectionPieces();
    }

    private static void damage(ServerPlayer player, HazardDefinition hazard) {
        var registry = player
            .level()
            .registryAccess()
            .registryOrThrow(Registries.DAMAGE_TYPE);

        var key = ResourceKey.create(
            Registries.DAMAGE_TYPE,
            hazard.damageType()
        );

        var holder = registry.getHolder(key);

        DamageSource source = holder.isPresent()
            ? new DamageSource(holder.get())
            : player.damageSources().magic();

        player.hurt(source, hazard.damage());
    }
}

package com.lumine.events;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;

import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.entity.player.PlayerDestroyItemEvent;
import net.minecraftforge.event.entity.item.ItemTossEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

public final class ItemEvents {

    @FunctionalInterface
    public interface Dispatcher {
        void emit(
            String event,
            ServerPlayer player,
            Map<String, String> data,
            Consumer<Boolean> cancel
        );
    }

    private final Dispatcher dispatcher;

    public ItemEvents(Dispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    private void emit(
        String event,
        ServerPlayer player,
        ItemStack stack,
        Map<String, String> extra,
        Consumer<Boolean> cancel
    ) {
        if (stack.isEmpty()) return;

        ResourceLocation id =
            ForgeRegistries.ITEMS.getKey(stack.getItem());

        if (id == null) return;

        Map<String, String> data = new HashMap<>(extra);

        data.put("itemId", id.toString());
        data.put("itemCount", Integer.toString(stack.getCount()));
        data.put("itemDamage", Integer.toString(stack.getDamageValue()));
        data.put("itemMaxDamage", Integer.toString(stack.getMaxDamage()));
        data.put("itemMaxStackSize", Integer.toString(stack.getMaxStackSize()));
        data.put("itemName", stack.getHoverName().getString());
        data.put("cancelable", Boolean.toString(cancel != null));

        dispatcher.emit(
            "item." + event,
            player,
            data,
            cancel
        );
    }

    private void interact(
        String name,
        PlayerInteractEvent event,
        Map<String, String> data
    ) {
        if (!(event.getEntity() instanceof ServerPlayer player))
            return;

        data.put("hand", event.getHand().name());

        emit(
            name,
            player,
            event.getItemStack(),
            data,
            canceled -> {
                event.setCanceled(canceled);

                event.setCancellationResult(
                    canceled
                        ? InteractionResult.SUCCESS
                        : InteractionResult.PASS
                );
            }
        );
    }

    @SubscribeEvent
    public void rightClicked(
        PlayerInteractEvent.RightClickItem event
    ) {
        interact(
            "rightClicked",
            event,
            new HashMap<>()
        );
    }

    @SubscribeEvent
    public void usedOnBlock(
        PlayerInteractEvent.RightClickBlock event
    ) {
        BlockPos pos = event.getPos();

        ResourceLocation blockId =
            ForgeRegistries.BLOCKS.getKey(
                event.getLevel()
                    .getBlockState(pos)
                    .getBlock()
            );

        Map<String, String> data = new HashMap<>();

        data.put("x", Integer.toString(pos.getX()));
        data.put("y", Integer.toString(pos.getY()));
        data.put("z", Integer.toString(pos.getZ()));

        if (blockId != null) {
            data.put("blockId", blockId.toString());
        }

        if (event.getFace() != null) {
            data.put("face", event.getFace().getName());
        }

        interact("usedOnBlock", event, data);
    }

    @SubscribeEvent
    public void usedOnEntity(
        PlayerInteractEvent.EntityInteract event
    ) {
        ResourceLocation type =
            ForgeRegistries.ENTITY_TYPES.getKey(
                event.getTarget().getType()
            );

        Map<String, String> data = new HashMap<>();

        data.put(
            "entityUuid",
            event.getTarget().getUUID().toString()
        );

        if (type != null) {
            data.put("entityType", type.toString());
        }

        interact("usedOnEntity", event, data);
    }

    @SubscribeEvent
    public void crafted(PlayerEvent.ItemCraftedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player))
            return;

        emit(
            "crafted",
            player,
            event.getCrafting(),
            Map.of(),
            null
        );
    }

    @SubscribeEvent
    public void smelted(PlayerEvent.ItemSmeltedEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player))
            return;

        emit(
            "smelted",
            player,
            event.getSmelting(),
            Map.of(),
            null
        );
    }

    @SubscribeEvent
    public void pickedUp(PlayerEvent.ItemPickupEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player))
            return;

        emit(
            "pickedUp",
            player,
            event.getStack(),
            Map.of(),
            null
        );
    }

    @SubscribeEvent
    public void dropped(ItemTossEvent event) {
        if (!(event.getPlayer() instanceof ServerPlayer player))
            return;

        emit(
            "dropped",
            player,
            event.getEntity().getItem(),
            Map.of(),
            null
        );
    }

    @SubscribeEvent
    public void consumed(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player))
            return;

        emit(
            "consumed",
            player,
            event.getItem(),
            Map.of(),
            null
        );
    }

    @SubscribeEvent
    public void destroyed(PlayerDestroyItemEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player))
            return;

        emit(
            "destroyed",
            player,
            event.getOriginal(),
            Map.of(),
            null
        );
    }
}

package com.lumine.commands;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

public final class HandCommand {

    private HandCommand() {}

    public static void register(
        CommandDispatcher<CommandSourceStack> dispatcher
    ) {
        dispatcher.register(
            Commands.literal("lumine").then(
                Commands.literal("hand").executes(context ->
                    execute(context.getSource())
                )
            )
        );
    }

    private static int execute(CommandSourceStack source) {
        if (source.getPlayer() == null) {
            source.sendFailure(
                Component.literal("This command requires a player.")
            );
            return 0;
        }

        ItemStack stack = source.getPlayer().getMainHandItem();

        if (stack.isEmpty()) {
            source.sendFailure(
                Component.literal("You are not holding an item.")
            );
            return 0;
        }

        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());

        if (id == null) {
            source.sendFailure(Component.literal("Item is not registered."));
            return 0;
        }

        source.sendSuccess(
            () ->
                Component.literal("===== Currently-held item =====").withStyle(
                    ChatFormatting.GOLD
                ),
            false
        );

        send(source, "Name", stack.getHoverName().getString());
        send(source, "ID", id.toString());
        send(source, "Count", String.valueOf(stack.getCount()));
        send(source, "Max Stack Size", String.valueOf(stack.getMaxStackSize()));

        CompoundTag nbt = stack.getTag();

        send(source, "NBT", nbt == null ? "{}" : nbt.toString());

        source.sendSuccess(
            () -> Component.literal("Tags:").withStyle(ChatFormatting.YELLOW),
            false
        );

        var tags = stack.getTags().toList();

        if (tags.isEmpty()) {
            send(source, " ", "None");
        } else {
            for (var tag : tags) {
                send(source, " ", "#" + tag.location());
            }
        }

        return 1;
    }

    private static void send(
        CommandSourceStack source,
        String label,
        String value
    ) {
        source.sendSuccess(
            () ->
                Component.literal(label + ": ")
                    .withStyle(ChatFormatting.GRAY)
                    .append(
                        Component.literal(value).withStyle(style ->
                            style
                                .withColor(ChatFormatting.AQUA)
                                .withClickEvent(
                                    new ClickEvent(
                                        ClickEvent.Action.COPY_TO_CLIPBOARD,
                                        value
                                    )
                                )
                                .withHoverEvent(
                                    new HoverEvent(
                                        HoverEvent.Action.SHOW_TEXT,
                                        Component.literal("Click to copy")
                                    )
                                )
                        )
                    ),
            false
        );
    }
}

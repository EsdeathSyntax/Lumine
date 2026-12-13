package com.lumine.commands;

import com.lumine.runtime.ScriptDebugger;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

public final class DebugCommand {

    private DebugCommand() {}

    public static void register(
        CommandDispatcher<CommandSourceStack> dispatcher
    ) {
        dispatcher.register(
            Commands.literal("lumine").then(
                Commands.literal("debug")
                    .requires(source -> source.hasPermission(2))
                    .then(
                        Commands.literal("on").executes(context ->
                            toggle(context.getSource(), true)
                        )
                    )
                    .then(
                        Commands.literal("off").executes(context ->
                            toggle(context.getSource(), false)
                        )
                    )
                    .then(
                        Commands.literal("status").executes(context -> {
                            context
                                .getSource()
                                .sendSuccess(
                                    () ->
                                        Component.literal(
                                            "Lumine debugging: " +
                                                ScriptDebugger.isEnabled()
                                        ),
                                    false
                                );

                            return 1;
                        })
                    )
            )
        );
    }

    private static int toggle(CommandSourceStack source, boolean enabled) {
        ScriptDebugger.setEnabled(enabled);

        source.sendSuccess(
            () ->
                Component.literal(
                    "Lumine debugging " + (enabled ? "enabled" : "disabled")
                ),
            false
        );

        return 1;
    }
}

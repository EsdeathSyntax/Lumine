package com.lumine.forge.client;

import com.lumine.compat.view.RecipeViewerReload;
import com.lumine.forge.Lumine;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(
    modid = "lumine",
    value = Dist.CLIENT,
    bus = Mod.EventBusSubscriber.Bus.FORGE
)
public final class ClientEvents {

    private static long tick;
    private static boolean attempted;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        var runtime = ClientScripts.get();
        if (!attempted) {
            attempted = true;
            try {
                runtime.ensureLoaded();
            } catch (RuntimeException e) {
                Lumine.LOGGER.error("Client scripts failed", e);
            }
        }
        runtime.emit(
            "client.tick",
            Map.of("tick", Long.toString(++tick)),
            h -> {}
        );
    }

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        if (!Minecraft.getInstance().isSameThread()) return;
        var stack = event.getItemStack();
        var id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (id == null) return;
        ClientScripts.get().emit(
            "client.tooltip",
            Map.of(
                "item",
                id.toString(),
                "count",
                Integer.toString(stack.getCount())
            ),
            h -> h.tooltip = event.getToolTip()
        );
    }

    @SubscribeEvent
    public static void screen(ScreenEvent.Opening event) {
        var screen = event.getNewScreen();
        ClientScripts.get().emit(
            "client.screen",
            Map.of("screen", screen == null ? "" : screen.getClass().getName()),
            h -> {}
        );
    }

    @SubscribeEvent
    public static void key(InputEvent.Key event) {
        ClientScripts.get().emit(
            "client.key",
            Map.of(
                "key",
                Integer.toString(event.getKey()),
                "action",
                Integer.toString(event.getAction()),
                "modifiers",
                Integer.toString(event.getModifiers())
            ),
            h -> {}
        );
    }

    @SubscribeEvent
    public static void hud(RenderGuiEvent.Post event) {
        var win = Minecraft.getInstance().getWindow();
        ClientScripts.get().emit(
            "client.hud",
            Map.of(
                "width",
                Integer.toString(win.getGuiScaledWidth()),
                "height",
                Integer.toString(win.getGuiScaledHeight())
            ),
            h -> h.graphics = event.getGuiGraphics()
        );
    }

    @SubscribeEvent
    public static void shutdown(
        net.minecraftforge.event.GameShuttingDownEvent event
    ) {
        ClientScripts.get().shutdown();
    }

    @SubscribeEvent
    public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(
            Commands.literal("lumineclient").then(
                Commands.literal("reload").executes(ctx -> {
                    var source = ctx.getSource();

                    try {
                        int count = ClientScripts.get().reload();
                        source.sendSuccess(
                            () ->
                                Component.literal(
                                    "Reloaded " + count + " client scripts"
                                ),
                            false
                        );

                        return 1;
                    } catch (RuntimeException e) {
                        Lumine.LOGGER.error("Client script reload failed", e);

                        Throwable cause = e;

                        while (
                            cause.getCause() != null &&
                            cause.getCause() != cause
                        ) {
                            cause = cause.getCause();
                        }

                        source.sendFailure(
                            Component.literal("[Lumine] Client reload failed")
                        );

                        source.sendFailure(
                            Component.literal(
                                cause.getClass().getSimpleName() +
                                    ": " +
                                    cause.getMessage()
                            )
                        );

                        return 0;
                    }
                })
            )
        );
    }
}

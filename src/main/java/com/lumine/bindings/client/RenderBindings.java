package com.lumine.bindings.client;

import com.lumine.forge.client.ClientHost;
import net.minecraft.client.Minecraft;

public final class RenderBindings {

    private RenderBindings() {}

    private static int number(String s) {
        return Integer.parseInt(s);
    }

    private static int color(String s) {
        return (int) Long.parseUnsignedLong(s, 16);
    }

    public static void text(ClientHost host, String[] args) {
        ClientHost.expect(args, 5);
        host.require("client.hud", args[0]);
        if (args[1].length() > 1024) throw new IllegalArgumentException(
            "Text too long"
        );
        host.graphics.drawString(
            Minecraft.getInstance().font,
            args[1],
            number(args[2]),
            number(args[3]),
            color(args[4]),
            true
        );
    }

    public static void fill(ClientHost host, String[] args) {
        ClientHost.expect(args, 6);
        host.require("client.hud", args[0]);
        host.graphics.fill(
            number(args[1]),
            number(args[2]),
            number(args[3]),
            number(args[4]),
            color(args[5])
        );
    }
}

package com.lumine.bindings.client;

import com.lumine.forge.client.ClientHost;
import net.minecraft.network.chat.Component;

public final class TooltipBindings {

    private TooltipBindings() {}

    public static void add(ClientHost host, String[] args) {
        ClientHost.expect(args, 2);
        host.require("client.tooltip", args[0]);
        if (args[1].length() > 1024) throw new IllegalArgumentException(
            "Tooltip too long"
        );
        host.tooltip.add(Component.literal(args[1]));
    }
}

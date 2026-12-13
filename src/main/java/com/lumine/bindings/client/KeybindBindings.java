package com.lumine.bindings.client;

import com.lumine.forge.client.ClientHost;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;

public final class KeybindBindings {

    private KeybindBindings() {}

    public static String down(String[] args) {
        ClientHost.expect(args, 1);
        int key = Integer.parseInt(args[0]);
        if (key < 32 || key > 348) throw new IllegalArgumentException(
            "Invalid GLFW key"
        );
        return Boolean.toString(
            InputConstants.isKeyDown(
                Minecraft.getInstance().getWindow().getWindow(),
                key
            )
        );
    }
}

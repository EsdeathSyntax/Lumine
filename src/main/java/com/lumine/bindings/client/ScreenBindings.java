package com.lumine.bindings.client;

import net.minecraft.client.Minecraft;

public final class ScreenBindings {

    private ScreenBindings() {}

    public static String name() {
        var screen = Minecraft.getInstance().screen;
        return screen == null ? "" : screen.getClass().getName();
    }
}

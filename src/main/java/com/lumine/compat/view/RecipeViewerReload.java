package com.lumine.compat.view;

import com.lumine.forge.Lumine;
import net.minecraft.client.Minecraft;
import net.minecraftforge.fml.ModList;

// handles reloading of EMI/JEI.

public final class RecipeViewerReload {

    private RecipeViewerReload() {}

    public static void reload() {
        Minecraft minecraft = Minecraft.getInstance();

        if (!minecraft.isSameThread()) {
            minecraft.execute(RecipeViewerReload::reload);
            return;
        }
        if (minecraft.level == null) {
            return;
        }

        if (ModList.get().isLoaded("emi")) {
            reloadEMI();
        }
    }

    private static void reloadEMI() {
        try {
            Class<?> manager = Class.forName(
                "dev.emi.emi.runtime.EmiReloadManager"
            );

            manager.getMethod("reload").invoke(null);

            Lumine.LOGGER.info("[RecipeViewer] EMI reload requested");
        } catch (ReflectiveOperationException | LinkageError e) {
            throw new IllegalStateException("Failed to reload EMI", e);
        }
    }
}

package com.lumine.forge.client;

import com.lumine.forge.Lumine;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

@Mod.EventBusSubscriber(
    modid = "lumine",
    value = Dist.CLIENT,
    bus = Mod.EventBusSubscriber.Bus.MOD
)
public final class ClientSetup {

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            try {
                ClientScripts.get().ensureLoaded();
            } catch (RuntimeException | LinkageError e) {
                Lumine.LOGGER.error("Failed to initialize client scripts", e);
            }
        });
    }
}

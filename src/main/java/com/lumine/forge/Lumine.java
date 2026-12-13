package com.lumine.forge;

import com.lumine.api.BindingRegistry;
import com.lumine.bindings.ItemBindings;
import com.lumine.bindings.PlatformBindings;
import com.lumine.bindings.RegistryBindings;
import com.lumine.commands.DebugCommand;
import com.lumine.commands.HandCommand;
import com.lumine.compat.CompatibilityLoader;
import com.lumine.content.Assets;
import com.lumine.content.LanguageGenerator;
import com.lumine.content.TagPack;
import com.lumine.content.hazard.HazardHandler;
import com.lumine.forge.client.FluidBucketColors;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;

// main mod things, initializations, and events registers.

@Mod(Lumine.ID)
public final class Lumine {

    public static final String ID = "lumine";
    public static final Logger LOGGER = LogUtils.getLogger();

    private final BindingRegistry bindings;
    private final MinecraftScripts scripts;

    private void registerCommands(RegisterCommandsEvent event) {
        HandCommand.register(event.getDispatcher());
        DebugCommand.register(event.getDispatcher());
    }

    public Lumine(FMLJavaModLoadingContext context) {
        this.bindings = new BindingRegistry();

        new PlatformBindings().registerBindings(bindings);
        new RegistryBindings().registerBindings(bindings);

        bindings.freeze();

        var modBus = context.getModEventBus();

        CompatibilityLoader.install(modBus);

        var root = FMLPaths.GAMEDIR.get().resolve(ID);

        this.scripts = new MinecraftScripts(root, bindings);

        scripts.loadStartupScripts();

        modBus.addListener(scripts.getContentRegistry()::populateCreativeTabs);
        modBus.addListener(scripts::registerContent);
        modBus.addListener(Assets::register);
        modBus.addListener(TagPack::register);
        modBus.addListener(com.lumine.content.VanillaRecipes::register);

        if (FMLEnvironment.dist == Dist.CLIENT) {
            modBus.addListener(FluidBucketColors::register);
        }

        MinecraftForge.EVENT_BUS.addListener(this::registerCommands);

        MinecraftForge.EVENT_BUS.register(HazardHandler.class);
        MinecraftForge.EVENT_BUS.register(scripts);
    }

    public BindingRegistry getBindings() {
        return bindings;
    }

    public MinecraftScripts getScripts() {
        return scripts;
    }
}

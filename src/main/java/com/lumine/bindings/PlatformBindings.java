package com.lumine.bindings;

import com.lumine.api.BindingRegistry;
import com.lumine.api.LuminePlugin;
import net.minecraftforge.fml.ModList;

public final class PlatformBindings implements LuminePlugin {

    @Override
    public String getId() {
        return "platform";
    }

    public static Boolean isModLoaded(String modid) {
        return ModList.get().isLoaded(modid) == true;
    }

    @Override
    public void registerBindings(BindingRegistry registry) {
        registry.register("platform.isModLoaded", 1, args ->
            Boolean.toString(ModList.get().isLoaded(args[0]))
        );

        registry.register("platform.getModVersion", 1, args ->
            ModList.get()
                .getModContainerById(args[0])
                .map(container ->
                    container.getModInfo().getVersion().toString()
                )
                .orElse("")
        );

        registry.register("platform.getModCount", 0, args ->
            Integer.toString(ModList.get().getMods().size())
        );

        registry.register("platform.getModIds", 0, args ->
            String.join(
                "\n",
                ModList.get()
                    .getMods()
                    .stream()
                    .map(mod -> mod.getModId())
                    .sorted()
                    .toList()
            )
        );

        registry.register("platform.getModName", 1, args ->
            ModList.get()
                .getModContainerById(args[0])
                .map(container -> container.getModInfo().getDisplayName())
                .orElse("")
        );

        registry.register("platform.getMinecraftVersion", 0, args -> "1.20.1");

        registry.register("platform.getLoader", 0, args -> "forge");
    }
}

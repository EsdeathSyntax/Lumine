package com.lumine.compat.gtceu;

import com.gregtechceu.gtceu.api.GTCEuAPI;
import com.gregtechceu.gtceu.api.machine.MachineDefinition;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.lumine.compat.CompatibilityLoader;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.eventbus.api.IEventBus;

public final class GTCEuBindings implements CompatibilityLoader.Bridge {

    private final GTCEuContentRegistry definitions =
        GTCEuContentRegistry.INSTANCE;

    private final GTMaterialsBridge materials;
    private final GTHeatingCoils heatingCoils;

    public GTCEuBindings(IEventBus bus) {
        materials = new GTMaterialsBridge(bus);
        heatingCoils = new GTHeatingCoils(bus);
        GTCEuPlugin.REGISTRATE.registerEventListeners(bus);

        bus.addGenericListener(GTRecipeType.class, this::registerTypes);

        bus.addGenericListener(MachineDefinition.class, this::registerMachines);

        bus.addListener(MachineAssets::addPack);
        bus.addListener(RuntimeRecipePack::register);
    }

    private void registerTypes(
        GTCEuAPI.RegisterEvent<ResourceLocation, GTRecipeType> event
    ) {
        definitions.freeze();

        RecipeTypeRegistry.registerAll(definitions.types());
    }

    private void registerMachines(
        GTCEuAPI.RegisterEvent<ResourceLocation, MachineDefinition> event
    ) {
        definitions.freeze();

        definitions.machines().forEach(MultiblockRegistry::register);
    }

    @Override
    public String call(String op, String[] args, boolean startup) {
        if (args.length != 2) {
            throw new IllegalArgumentException("Expected ID and JSON options");
        }

        if (!startup) {
            if (op.equals("gtceu.recipe")) {
                return RuntimeRecipeRegistry.add(args[0], args[1]).toString();
            }

            throw new IllegalStateException(op + " requires startup scripts");
        }

        return switch (op) {
            case "gtceu.heatingCoil" -> heatingCoils.add(args[0], args[1]);
            case
                "gtceu.material",
                "gtceu.modifyMaterial",
                "gtceu.iconSet",
                "gtceu.element" -> materials.add(op, args[0], args[1]);
            default -> definitions.add(op, args[0], args[1]).toString();
        };
    }

    @Override
    public void beginReload() {
        RuntimeRecipeRegistry.begin();
    }

    @Override
    public void prepareReload() {
        RuntimeRecipeRegistry.prepare();
        RuntimeRecipePack.rebuild();
    }

    @Override
    public void commitReload() {
        RuntimeRecipeRegistry.commit();
    }

    @Override
    public void abortReload() {
        RuntimeRecipeRegistry.abort();
        RuntimeRecipePack.rebuild();
    }

    @Override
    public void clearRuntime() {
        RuntimeRecipeRegistry.clear();
        RuntimeRecipePack.rebuild();
    }

    @Override
    public void drain(BiConsumer<String, Map<String, String>> sink) {
        MachineEvents.drain(sink);
    }

    @Override
    public void clearEvents() {
        MachineEvents.clear();
    }
}

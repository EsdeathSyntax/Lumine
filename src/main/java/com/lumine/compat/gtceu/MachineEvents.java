package com.lumine.compat.gtceu;

import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.ActionResult;
import com.gregtechceu.gtceu.api.recipe.GTRecipe;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiConsumer;
import net.minecraft.server.level.ServerLevel;

public final class MachineEvents {

    private record Event(String name, Map<String, String> fields) {}

    private static final ArrayDeque<Event> QUEUE = new ArrayDeque<>();
    private static final int MAX = 4096;

    private static synchronized void offer(Event event) {
        if (QUEUE.size() < MAX) QUEUE.addLast(event);
    }

    static synchronized void clear() {
        QUEUE.clear();
    }

    private static synchronized Event poll() {
        return QUEUE.pollFirst();
    }

    static void drain(BiConsumer<String, Map<String, String>> sink) {
        for (int i = 0; i < 256; i++) {
            Event e = poll();
            if (e == null) return;
            sink.accept(e.name(), e.fields());
        }
    }

    public static final class ScriptMachine
        extends WorkableElectricMultiblockMachine
    {

        public ScriptMachine(IMachineBlockEntity holder) {
            super(holder);
        }

        private void publish(String name) {
            publish(name, null);
        }

        private void publish(String name, GTRecipe recipe) {
            if (!(getLevel() instanceof ServerLevel level)) return;
            var pos = getPos();
            var fields = new HashMap<>(
                Map.of(
                    "machineId",
                    getDefinition().getId().toString(),
                    "dimension",
                    level.dimension().location().toString(),
                    "x",
                    Integer.toString(pos.getX()),
                    "y",
                    Integer.toString(pos.getY()),
                    "z",
                    Integer.toString(pos.getZ())
                )
            );
            if (recipe != null && recipe.id != null) fields.put(
                "recipeId",
                recipe.id.toString()
            );
            offer(new Event("gtceu." + name, Map.copyOf(fields)));
        }

        @Override
        protected RecipeLogic createRecipeLogic(Object... args) {
            return new RecipeLogic(this) {
                @Override
                protected ActionResult handleRecipeIO(GTRecipe recipe, IO io) {
                    ActionResult result = super.handleRecipeIO(recipe, io);
                    if (result.isSuccess()) {
                        if (io == IO.IN) publish("recipeStarted", recipe);
                        else if (io == IO.OUT) publish(
                            "recipeFinished",
                            recipe
                        );
                    }
                    return result;
                }
            };
        }

        @Override
        public void onStructureFormed() {
            boolean before = isFormed();
            super.onStructureFormed();
            if (!before) publish("formed");
        }

        @Override
        public void onStructureInvalid() {
            boolean before = isFormed();
            super.onStructureInvalid();
            if (before) publish("invalidated");
        }
    }
}

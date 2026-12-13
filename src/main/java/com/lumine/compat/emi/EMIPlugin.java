package com.lumine.compat.emi;

import com.lumine.compat.view.RecipeViewerRegistry;
import com.lumine.forge.Lumine;
import com.lumine.runtime.ScriptDebugger;
import dev.emi.emi.api.EmiEntrypoint;
import dev.emi.emi.api.EmiPlugin;
import dev.emi.emi.api.EmiRegistry;
import dev.emi.emi.api.recipe.EmiInfoRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import java.util.List;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.registries.ForgeRegistries;

// as of writing this, i have an incredible 52 errors and 20 warnings; despite all that, this project still works.

@EmiEntrypoint
public final class EMIPlugin implements EmiPlugin {

    @Override
    public void register(EmiRegistry registry) {
        var hiddenItems = Set.copyOf(RecipeViewerRegistry.hiddenItems());

        var hiddenRecipes = Set.copyOf(RecipeViewerRegistry.hiddenRecipes());

        var information = List.copyOf(RecipeViewerRegistry.information());

        var aliases = List.copyOf(RecipeViewerRegistry.aliases());

        Lumine.LOGGER.info("[Lumine; EMI] Registering Lumine compatibility");

        Lumine.LOGGER.info(
            "[Lumine; EMI] Rules: {} items, {} recipes, {} information, {} aliases",
            hiddenItems.size(),
            hiddenRecipes.size(),
            information.size(),
            aliases.size()
        );

        registry.removeEmiStacks(emiStack -> {
            ItemStack stack = emiStack.getItemStack();

            if (stack.isEmpty()) {
                return false;
            }

            boolean hidden = shouldHide(stack, hiddenItems);

            if (hidden && ScriptDebugger.isEnabled()) {
                Lumine.LOGGER.info(
                    "[Lumine; EMI] Removing stack: {} | NBT: {}",
                    ForgeRegistries.ITEMS.getKey(stack.getItem()),
                    stack.getTag()
                );
            }

            return hidden;
        });

        registry.removeRecipes(recipe -> {
            boolean hiddenById =
                recipe.getId() != null &&
                hiddenRecipes.contains(recipe.getId());

            boolean hiddenByOutput = recipe
                .getOutputs()
                .stream()
                .map(EmiStack::getItemStack)
                .anyMatch(stack -> shouldHide(stack, hiddenItems));

            boolean hidden = hiddenById || hiddenByOutput;

            if (hidden && ScriptDebugger.isEnabled()) {
                Lumine.LOGGER.info(
                    "[Lumine; EMI] Hiding recipe: {} | Reason: {}",
                    recipe.getId(),
                    hiddenById ? "Recipe ID" : "Matching output"
                );
            }

            return hidden;
        });

        for (var info : information) {
            List<EmiIngredient> ingredients = RecipeViewerRegistry.resolve(
                info.selector()
            )
                .stream()
                .filter(stack -> !shouldHide(stack, hiddenItems))
                .<EmiIngredient>map(EmiStack::of)
                .toList();

            if (ingredients.isEmpty()) {
                continue;
            }

            registry.addRecipe(
                new EmiInfoRecipe(
                    ingredients,
                    List.of(Component.literal(info.description())),
                    null
                )
            );
        }

        for (var alias : aliases) {
            for (var stack : RecipeViewerRegistry.resolve(alias.selector())) {
                if (shouldHide(stack, hiddenItems)) {
                    continue;
                }

                registry.addAlias(
                    EmiStack.of(stack),
                    Component.literal(alias.name())
                );
            }
        }

        Lumine.LOGGER.info(
            "[Lumine; EMI] Lumine compatibility registration submitted"
        );
    }

    private static boolean shouldHide(
        ItemStack stack,
        Set<RecipeViewerRegistry.HiddenItem> rules
    ) {
        if (stack.isEmpty()) {
            return false;
        }

        return rules
            .stream()
            .anyMatch(rule -> RecipeViewerRegistry.matches(stack, rule));
    }
}

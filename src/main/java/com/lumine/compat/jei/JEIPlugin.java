package com.lumine.compat.jei;

import com.lumine.compat.view.RecipeViewerRegistry;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

@JeiPlugin
public final class JEIPlugin implements IModPlugin {

    private static final ResourceLocation ID = Objects.requireNonNull(
        ResourceLocation.tryParse("lumine:jei")
    );

    @Override
    public ResourceLocation getPluginUid() {
        return ID;
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        for (var info : RecipeViewerRegistry.information()) {
            List<ItemStack> stacks = RecipeViewerRegistry.resolve(
                info.selector()
            );

            if (!stacks.isEmpty()) {
                registration.addIngredientInfo(
                    stacks,
                    VanillaTypes.ITEM_STACK,
                    Component.literal(info.description())
                );
            }
        }
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        var hiddenItems = RecipeViewerRegistry.hiddenItems();
        var manager = runtime.getIngredientManager();

        var hidden = manager
            .getAllIngredients(VanillaTypes.ITEM_STACK)
            .stream()
            .filter(stack ->
                hiddenItems
                    .stream()
                    .anyMatch(rule -> RecipeViewerRegistry.matches(stack, rule))
            )
            .toList();

        if (!hidden.isEmpty()) {
            manager.removeIngredientsAtRuntime(VanillaTypes.ITEM_STACK, hidden);
        }

        var recipes = runtime.getRecipeManager();

        recipes
            .createRecipeCategoryLookup()
            .get()
            .forEach(category -> hideRecipes(recipes, category));
    }

    private static <T> void hideRecipes(
        IRecipeManager manager,
        IRecipeCategory<T> category
    ) {
        RecipeType<T> type = category.getRecipeType();
        var ids = RecipeViewerRegistry.hiddenRecipes();

        var hidden = manager
            .createRecipeLookup(type)
            .get()
            .filter(recipe -> {
                var id = category.getRegistryName(recipe);
                return id != null && ids.contains(id);
            })
            .toList();

        if (!hidden.isEmpty()) {
            manager.hideRecipes(type, hidden);
        }
    }
}

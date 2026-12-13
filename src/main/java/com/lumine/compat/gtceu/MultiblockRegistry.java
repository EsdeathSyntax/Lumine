package com.lumine.compat.gtceu;

import com.gregtechceu.gtceu.api.data.RotationState;
import com.gregtechceu.gtceu.api.recipe.GTRecipeType;
import com.gregtechceu.gtceu.common.data.GTRecipeModifiers;
import java.util.Locale;

final class MultiblockRegistry {

    private static RotationState parseRotation(String rotation) {
        return switch (rotation.toLowerCase(Locale.ROOT)) {
            case "horizontal" -> RotationState.NON_Y_AXIS;
            case "all" -> RotationState.ALL;
            case "none" -> RotationState.NONE;
            default -> throw new IllegalArgumentException(
                "Unknown rotation state: " + rotation
            );
        };
    }

    static void register(MultiblockDefinition spec) {
        GTRecipeType[] types = spec
            .recipeTypes()
            .stream()
            .map(RecipeTypeRegistry::resolve)
            .toArray(GTRecipeType[]::new);

        var builder = GTCEuPlugin.REGISTRATE.multiblock(
            spec.id().getPath(),
            MachineEvents.ScriptMachine::new
        )
            .langValue(spec.name())
            .rotationState(parseRotation(spec.rotation()))
            .allowFlip(spec.allowFlip())
            .allowExtendedFacing(spec.rotation().equals("all"))
            .recipeTypes(types)
            .appearanceBlock(() -> PredicateCompiler.block(spec.casing()))
            .pattern(def -> PatternCompiler.compile(spec, def))
            .workableCasingModel(spec.casingModel(), spec.overlayModel())
            .generator(spec.generator());

        switch (spec.overclock()) {
            case "non_perfect" -> builder.recipeModifiers(
                GTRecipeModifiers.OC_NON_PERFECT
            );
            case "perfect" -> builder.recipeModifiers(
                GTRecipeModifiers.OC_PERFECT
            );
            case "none" -> {
                builder.noRecipeModifier();
            }
            default -> {
                builder.noRecipeModifier();
            }
        }

        builder.register();
    }
}

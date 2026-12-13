package com.lumine.compat.view;

// utility for EMI/JEI recipe/item modifications..

public final class RecipeViewerBindings {

    private RecipeViewerBindings() {}

    public static String call(
        String operation,
        String[] args,
        boolean startup
    ) {
        switch (operation) {
            case "view.hideRecipe" -> {
                expect(args, 1);
                RecipeViewerRegistry.hideRecipe(args[0]);
            }
            case "view.removeAndHide", "recipeviewer.hideItem" -> {
                if (args.length < 1 || args.length > 3) {
                    throw new IllegalArgumentException(
                        "Expected selector, optional NBT and optional inversion"
                    );
                }

                RecipeViewerRegistry.removeAndHide(
                    args[0],
                    args.length >= 2 ? args[1] : null,
                    args.length >= 3 && Boolean.parseBoolean(args[2])
                );
            }
            case "view.addInformation" -> {
                if (!startup) {
                    throw new IllegalStateException(
                        "Non-hiding view definitions require a startup script."
                    );
                }
                expect(args, 2);

                RecipeViewerRegistry.addInformation(args[0], args[1]);
            }
            case "view.addAlias" -> {
                if (!startup) {
                    throw new IllegalStateException(
                        "Non-hiding view definitions require a startup script."
                    );
                }
                expect(args, 2);

                RecipeViewerRegistry.addAlias(args[0], args[1]);
            }
            default -> throw new IllegalArgumentException(
                "Unknown recipe viewer operation: " + operation
            );
        }

        return "";
    }

    private static void expect(String[] args, int amount) {
        if (args.length != amount) {
            throw new IllegalArgumentException(
                "Expected " + amount + " arguments"
            );
        }
    }
}

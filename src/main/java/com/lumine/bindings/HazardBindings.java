package com.lumine.bindings;

import com.google.gson.JsonParser;
import com.lumine.content.hazard.HazardDefinition;
import com.lumine.content.hazard.HazardRegistry;
import java.util.Locale;

public final class HazardBindings {

    private HazardBindings() {}

    public static String call(String operation, String[] args) {
        return switch (operation) {
            case "hazard.register" -> {
                requireArgs(args, 3);

                HazardRegistry.register(
                    HazardDefinition.parse(
                        parseType(args[0]),
                        args[1],
                        JsonParser.parseString(args[2]).getAsJsonObject()
                    )
                );

                yield "true";
            }
            case "hazard.remove" -> {
                requireArgs(args, 2);

                yield Boolean.toString(
                    HazardRegistry.remove(parseType(args[0]), args[1])
                );
            }
            case "hazard.clear" -> {
                requireArgs(args, 0);

                HazardRegistry.clear();

                yield "true";
            }
            default -> throw new IllegalArgumentException(
                "Unknown hazard operation: " + operation
            );
        };
    }

    private static HazardDefinition.Type parseType(String type) {
        return HazardDefinition.Type.valueOf(type.toUpperCase(Locale.ROOT));
    }

    private static void requireArgs(String[] args, int expected) {
        if (args.length != expected) {
            throw new IllegalArgumentException(
                "Expected " + expected + " arguments"
            );
        }
    }
}

package com.lumine.bindings;

import com.lumine.api.tag.TagRegistry;
import com.lumine.api.tag.TagType;

public final class TagBindings {

    private TagBindings() {}

    public static String mutate(
        TagRegistry registry,
        String operation,
        String[] args
    ) {
        if (args.length < 2) {
            throw new IllegalArgumentException(
                "Missing tag type or identifier"
            );
        }

        TagType type = TagType.parse(args[0]);
        String id = args[1];

        switch (operation) {
            case "tag.create" -> {
                registry.get(type, id);
            }
            case "tag.add", "tag.remove" -> {
                if (args.length != 4) {
                    throw new IllegalArgumentException(
                        "Expected type, tag, entry and required"
                    );
                }

                boolean required;

                if (args[3].equals("true")) {
                    required = true;
                } else if (args[3].equals("false")) {
                    required = false;
                } else {
                    throw new IllegalArgumentException("Invalid required flag");
                }

                if (operation.equals("tag.add")) {
                    registry.add(type, id, args[2], required);
                } else {
                    registry.remove(type, id, args[2], required);
                }
            }
            case "tag.clear" -> {
                registry.clear(type, id);
            }
            default -> throw new IllegalArgumentException(
                "Unknown tag operation: " + operation
            );
        }

        return "";
    }
}

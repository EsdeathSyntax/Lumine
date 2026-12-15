package com.lumine.content.hazard;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

public final class HazardRegistry {

    private HazardRegistry() {}

    private record Key(
        HazardDefinition.Type type,
        ResourceLocation id,
        boolean tag
    ) {}

    private static final Map<Key, HazardDefinition> DEFINITIONS =
        new LinkedHashMap<>();

    private static volatile List<HazardDefinition> snapshot = List.of();

    public static synchronized void register(HazardDefinition definition) {
        DEFINITIONS.put(
            new Key(definition.type(), definition.id(), definition.tag()),
            definition
        );

        refresh();
    }

    public static synchronized boolean remove(
        HazardDefinition.Type type,
        String selector
    ) {
        boolean tag = selector.startsWith("#");

        ResourceLocation id = ResourceLocation.tryParse(
            tag ? selector.substring(1) : selector
        );

        boolean removed = DEFINITIONS.remove(new Key(type, id, tag)) != null;

        refresh();

        return removed;
    }

    public static synchronized void clear() {
        DEFINITIONS.clear();
        refresh();
    }

    public static List<HazardDefinition> getAll() {
        return snapshot;
    }

    private static void refresh() {
        snapshot = List.copyOf(DEFINITIONS.values());
    }
}

package com.lumine.api.tag;

import java.util.Locale;

public enum TagType {
    ITEM("items"),
    BLOCK("blocks"),
    FLUID("fluids"),
    ENTITY_TYPE("entity_types"),
    GAME_EVENT("game_events");

    private final String directory;

    TagType(String directory) {
        this.directory = directory;
    }

    public String directory() {
        return directory;
    }

    public static TagType parse(String value) {
        return valueOf(value.toUpperCase(Locale.ROOT));
    }
}

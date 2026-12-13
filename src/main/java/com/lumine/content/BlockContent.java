package com.lumine.content;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

public final class BlockContent {

    private BlockContent() {}

    private static SoundType getSound(String name) {
        return switch (name) {
            case "metal" -> SoundType.METAL;
            case "wood" -> SoundType.WOOD;
            case "glass" -> SoundType.GLASS;
            case "gravel" -> SoundType.GRAVEL;
            case "sand" -> SoundType.SAND;
            case "grass" -> SoundType.GRASS;
            case "wool" -> SoundType.WOOL;
            case "slime" -> SoundType.SLIME_BLOCK;
            case "snow" -> SoundType.SNOW;
            case "stone" -> SoundType.STONE;
            default -> throw new IllegalArgumentException(
                "Unknown block sound: " + name
            );
        };
    }

    private static MapColor getMapColor(String name) {
        return switch (name) {
            case "red" -> MapColor.COLOR_RED;
            case "green" -> MapColor.COLOR_GREEN;
            case "blue" -> MapColor.COLOR_BLUE;
            case "yellow" -> MapColor.COLOR_YELLOW;
            case "purple" -> MapColor.COLOR_PURPLE;
            case "black" -> MapColor.COLOR_BLACK;
            case "white" -> MapColor.SNOW;
            case "orange" -> MapColor.COLOR_ORANGE;
            case "metal" -> MapColor.METAL;
            case "stone" -> MapColor.STONE;
            default -> throw new IllegalArgumentException(
                "Unknown map color: " + name
            );
        };
    }

    public static Block create(ContentProperties data) {
        BlockBehaviour.Properties properties = BlockBehaviour.Properties.of();

        properties.strength(
            data.decimal("hardness", 1.5f),
            data.decimal("resistance", 6.0f)
        );

        properties.sound(getSound(data.string("sound", "stone")));

        properties.mapColor(getMapColor(data.string("mapColor", "stone")));

        int light = Math.max(0, Math.min(15, data.integer("lightLevel", 0)));

        properties.lightLevel(state -> light);

        properties.friction(data.decimal("friction", 0.6f));

        properties.speedFactor(data.decimal("speedFactor", 1.0f));

        properties.jumpFactor(data.decimal("jumpFactor", 1.0f));

        if (data.bool("requiresCorrectTool", false)) {
            properties.requiresCorrectToolForDrops();
        }

        if (data.bool("noCollision", false)) {
            properties.noCollission();
        }

        if (data.bool("noOcclusion", false)) {
            properties.noOcclusion();
        }

        if (data.bool("randomTicks", false)) {
            properties.randomTicks();
        }

        if (data.bool("noLootTable", false)) {
            properties.noLootTable();
        }

        return new Block(properties);
    }
}

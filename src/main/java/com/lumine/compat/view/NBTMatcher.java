package com.lumine.compat.view;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.world.item.ItemStack;

// parses and matches NBTs.

public final class NBTMatcher {

    private NBTMatcher() {}

    public static CompoundTag parse(String snbt) {
        try {
            return TagParser.parseTag(snbt);
        } catch (CommandSyntaxException e) {
            throw new IllegalArgumentException("Invalid SNBT: " + snbt, e);
        }
    }

    public static boolean contains(ItemStack stack, CompoundTag required) {
        if (required == null) {
            return true;
        }

        CompoundTag actual = stack.getTag();

        return actual != null && NbtUtils.compareNbt(required, actual, true);
    }
}

package com.lumine.compat.view;

import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.registries.ForgeRegistries;

// holds definitions of all recipe/item modifications to be reused.

public final class RecipeViewerRegistry {

    public record Information(String selector, String description) {}

    public record Alias(String selector, String name) {}

    public record HiddenItem(
        String selector,
        CompoundTag nbt,
        boolean inverted
    ) {}

    private static final Set<HiddenItem> HIDDEN_ITEMS = new LinkedHashSet<>();

    private static final Set<ResourceLocation> HIDDEN_RECIPES =
        new LinkedHashSet<>();

    private static final List<Information> INFORMATION = new ArrayList<>();

    private static final List<Alias> ALIASES = new ArrayList<>();

    private RecipeViewerRegistry() {}

    public static synchronized void hideItem(String selector) {
        hideItem(selector, null, null);
    }

    public static synchronized void hideItem(
        String selector,
        String snbt,
        Boolean __inverted
    ) {
        validate(selector);

        CompoundTag nbt =
            snbt == null || snbt.isBlank() ? null : NBTMatcher.parse(snbt);

        Boolean bool = __inverted != null ? __inverted : false;

        HIDDEN_ITEMS.add(new HiddenItem(selector, nbt, bool));
    }

    public static synchronized Set<HiddenItem> hiddenItems() {
        return Set.copyOf(HIDDEN_ITEMS);
    }

    public static synchronized void hideRecipe(String id) {
        HIDDEN_RECIPES.add(parseId(id));
    }

    public static synchronized void addInformation(
        String selector,
        String description
    ) {
        validate(selector);
        INFORMATION.add(new Information(selector, description));
    }

    public static synchronized void addAlias(String selector, String alias) {
        validate(selector);
        ALIASES.add(new Alias(selector, alias));
    }

    public static synchronized Set<ResourceLocation> hiddenRecipes() {
        return Set.copyOf(HIDDEN_RECIPES);
    }

    public static synchronized List<Information> information() {
        return List.copyOf(INFORMATION);
    }

    public static synchronized List<Alias> aliases() {
        return List.copyOf(ALIASES);
    }

    public static synchronized void removeAndHide(String selector) {
        removeAndHide(selector, null, false);
    }

    public static synchronized void removeAndHide(String selector, String nbt) {
        removeAndHide(selector, nbt, false);
    }

    public static synchronized void removeAndHide(
        String selector,
        String nbt,
        boolean inverted
    ) {
        validate(selector);

        CompoundTag required =
            nbt == null || nbt.isBlank() ? null : NBTMatcher.parse(nbt);

        if (inverted && required == null) {
            throw new IllegalArgumentException("Inverse matching requires NBT");
        }

        HIDDEN_ITEMS.add(new HiddenItem(selector, required, inverted));
    }

    public static synchronized void clear() {
        HIDDEN_ITEMS.clear();
        HIDDEN_RECIPES.clear();
        INFORMATION.clear();
        ALIASES.clear();
    }

    public static boolean matches(ItemStack stack, HiddenItem rule) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }

        if (!matches(stack, rule.selector())) {
            return false;
        }

        CompoundTag required = rule.nbt();

        if (required == null || required.isEmpty()) {
            return !rule.inverted();
        }

        boolean matched = NBTMatcher.contains(stack, required);

        return rule.inverted() ? !matched : matched;
    }

    public static boolean matches(ItemStack stack, String selector) {
        if (stack.isEmpty()) {
            return false;
        }

        if (selector.startsWith("#")) {
            var id = parseId(selector.substring(1));

            return stack.getTags().anyMatch(tag -> tag.location().equals(id));
        }

        return parseId(selector).equals(
            ForgeRegistries.ITEMS.getKey(stack.getItem())
        );
    }

    public static List<ItemStack> resolve(String selector) {
        if (selector.startsWith("#")) {
            return ForgeRegistries.ITEMS.getValues()
                .stream()
                .filter(item -> item != Items.AIR)
                .map(ItemStack::new)
                .filter(stack -> matches(stack, selector))
                .toList();
        }

        var item = ForgeRegistries.ITEMS.getValue(parseId(selector));

        if (item == null || item == Items.AIR) {
            return List.of();
        }

        return List.of(new ItemStack(item));
    }

    private static void validate(String selector) {
        parseId(selector.startsWith("#") ? selector.substring(1) : selector);
    }

    private static ResourceLocation parseId(String value) {
        var id = ResourceLocation.tryParse(value);

        if (id == null) {
            throw new IllegalArgumentException(
                "Invalid resource location: " + value
            );
        }

        return id;
    }
}

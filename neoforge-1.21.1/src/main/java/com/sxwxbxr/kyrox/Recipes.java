package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Craft;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.neoforged.neoforge.client.event.RecipesUpdatedEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Recipes the server has told the client; in this version all of them. */
public final class Recipes {
    private record Raw(String id, Recipe<?> recipe) {}

    private static Map<String, List<Raw>> byResult;
    private static final Map<String, List<Craft.Recipe>> READ = new HashMap<>();

    private Recipes() {}

    static void listen() {
        NeoForge.EVENT_BUS.addListener(RecipesUpdatedEvent.class, e -> byResult = null);
    }

    public static String id(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
    }

    /** Reads new recipes; to be called before a series of {@link #of}. */
    public static void refresh(LocalPlayer p) {
        if (byResult != null) return;
        byResult = new HashMap<>();
        READ.clear();
        var manager = p.level().getRecipeManager();
        for (RecipeHolder<?> h : manager.getRecipes()) {
            var type = h.value().getType();
            if (type != RecipeType.CRAFTING && type != RecipeType.SMELTING && type != RecipeType.BLASTING) continue;
            ItemStack result = h.value().getResultItem(p.registryAccess());
            // Results with own data, such as filled potions, are not simply this item.
            if (!result.isEmpty() && result.getComponentsPatch().isEmpty()) byResult.computeIfAbsent(id(result), k -> new ArrayList<>()).add(new Raw(h.id().toString(), h.value()));
        }
        Kyrox.LOG.info("Recipes for {} items", byResult.size());
    }

    /** All recipes that make this item. */
    public static List<Craft.Recipe> of(LocalPlayer p, String item) {
        return READ.computeIfAbsent(item, k -> {
            List<Craft.Recipe> out = new ArrayList<>();
            for (Raw r : byResult.getOrDefault(k, List.of())) {
                Craft.Recipe read = read(p, r, k);
                if (read != null) out.add(read);
            }
            return out;
        });
    }

    private static Craft.Recipe read(LocalPlayer p, Raw r, String item) {
        int count = r.recipe.getResultItem(p.registryAccess()).getCount();
        Craft.Kind kind = Craft.Kind.GRID;
        int width = 0;
        List<Ingredient> in = r.recipe.getIngredients();
        if (r.recipe instanceof ShapedRecipe s) {
            if (s.getWidth() > 3 || s.getHeight() > 3) return null;
            width = s.getWidth();
        } else if (r.recipe instanceof AbstractCookingRecipe) {
            kind = r.recipe.getType() == RecipeType.SMELTING ? Craft.Kind.SMELT : Craft.Kind.BLAST;
        } else if (!(r.recipe instanceof ShapelessRecipe) || in.size() > 9) {
            return null;
        }
        List<List<String>> slots = new ArrayList<>();
        for (Ingredient d : in) {
            Set<String> items = new LinkedHashSet<>();
            for (ItemStack s : d.getItems()) if (!s.isEmpty() && s.getComponentsPatch().isEmpty()) items.add(id(s));
            if (items.isEmpty() && !d.isEmpty()) return null;
            slots.add(List.copyOf(items));
        }
        return new Craft.Recipe(r.id, item, count, kind, width, slots);
    }
}

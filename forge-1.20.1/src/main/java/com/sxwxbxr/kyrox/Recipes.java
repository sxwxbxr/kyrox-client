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
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraftforge.client.event.RecipesUpdatedEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.crafting.IShapedRecipe;

/** The server tells the client all recipes. */
public final class Recipes {
    private static Map<String, List<Recipe<?>>> byResult;
    private static final Map<String, List<Craft.Recipe>> READ = new HashMap<>();

    private Recipes() {}

    static void listen() {
        MinecraftForge.EVENT_BUS.addListener((RecipesUpdatedEvent e) -> byResult = null);
    }

    public static String id(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
    }

    /** Carries no data of its own. An unused tool only says that it has no damage, which counts as none. */
    public static boolean plain(ItemStack s) {
        var tag = s.getTag();
        return tag == null || tag.getAllKeys().equals(Set.of("Damage")) && s.getDamageValue() == 0;
    }

    /** Reads new recipes; to be called before a series of {@link #of}. */
    public static void refresh(LocalPlayer p) {
        if (byResult != null) return;
        byResult = new HashMap<>();
        READ.clear();
        for (Recipe<?> r : p.level().getRecipeManager().getRecipes()) {
            var type = r.getType();
            if (type != RecipeType.CRAFTING && type != RecipeType.SMELTING && type != RecipeType.BLASTING) continue;
            ItemStack result = r.getResultItem(p.level().registryAccess());
            // Results with own data, such as filled potions, are not simply this item.
            if (!result.isEmpty() && plain(result)) byResult.computeIfAbsent(id(result), k -> new ArrayList<>()).add(r);
        }
        Kyrox.LOG.info("Recipes for {} items", byResult.size());
    }

    /** All recipes that make this item. */
    public static List<Craft.Recipe> of(LocalPlayer p, String item) {
        return READ.computeIfAbsent(item, k -> {
            List<Craft.Recipe> out = new ArrayList<>();
            for (Recipe<?> r : byResult.getOrDefault(k, List.of())) {
                Craft.Recipe read = read(p, r, k);
                if (read != null) out.add(read);
            }
            return out;
        });
    }

    private static Craft.Recipe read(LocalPlayer p, Recipe<?> r, String item) {
        int count = r.getResultItem(p.level().registryAccess()).getCount();
        Craft.Kind kind = r.getType() == RecipeType.SMELTING ? Craft.Kind.SMELT : r.getType() == RecipeType.BLASTING ? Craft.Kind.BLAST : Craft.Kind.GRID;
        int width = 0;
        List<Ingredient> in = r.getIngredients();
        if (kind != Craft.Kind.GRID) {
            if (in.size() != 1) return null;
        } else if (r instanceof IShapedRecipe<?> s) {
            if (s.getRecipeWidth() > 3 || s.getRecipeHeight() > 3) return null;
            width = s.getRecipeWidth();
        } else if (!(r instanceof ShapelessRecipe) || in.size() > 9) return null;
        List<List<String>> slots = new ArrayList<>();
        for (Ingredient i : in) {
            Set<String> items = new LinkedHashSet<>();
            for (ItemStack s : i.getItems()) if (!s.isEmpty() && plain(s)) items.add(id(s));
            if (items.isEmpty() && !i.isEmpty()) return null;
            slots.add(List.copyOf(items));
        }
        return new Craft.Recipe(r.getId().toString(), item, count, kind, width, slots);
    }
}

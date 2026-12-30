package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Craft;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.FurnaceRecipes;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.item.crafting.Ingredient;
import net.minecraft.item.crafting.ShapelessRecipes;
import net.minecraft.util.NonNullList;
import net.minecraftforge.common.crafting.IShapedRecipe;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.oredict.OreDictionary;
import net.minecraftforge.oredict.ShapelessOreRecipe;

/** The client of 1.12 has all recipes itself. Items are "namespace:path", with ":meta" for a subtype other than 0. */
public final class Recipes {
    private static Map<String, List<Object>> byResult;
    private static final Map<String, List<Craft.Recipe>> READ = new HashMap<>();

    private Recipes() {}

    public static String id(ItemStack s) {
        String name = String.valueOf(s.getItem().getRegistryName());
        return s.getHasSubtypes() && s.getMetadata() != 0 ? name + ":" + s.getMetadata() : name;
    }

    /** One item of this id. */
    public static ItemStack stack(String id) {
        int meta = id.indexOf(':', id.indexOf(':') + 1);
        Item item = Item.getByNameOrId(meta < 0 ? id : id.substring(0, meta));
        return item == null ? ItemStack.EMPTY : new ItemStack(item, 1, meta < 0 ? 0 : Integer.parseInt(id.substring(meta + 1)));
    }

    /** Items of this id in the main inventory. */
    public static int count(EntityPlayer p, String id) {
        return p.inventory.mainInventory.stream().filter(s -> !s.isEmpty() && id(s).equals(id)).mapToInt(ItemStack::getCount).sum();
    }

    /** Carries no data of its own and is not worn. */
    public static boolean plain(ItemStack s) {
        return !s.hasTagCompound() && !(s.isItemStackDamageable() && s.getItemDamage() != 0);
    }

    /** A wildcard stands for every subtype. */
    public static List<ItemStack> expand(ItemStack s) {
        NonNullList<ItemStack> out = NonNullList.create();
        if (s.getMetadata() != OreDictionary.WILDCARD_VALUE) out.add(s);
        else if (s.getHasSubtypes()) s.getItem().getSubItems(CreativeTabs.SEARCH, out);
        else out.add(new ItemStack(s.getItem()));
        return out;
    }

    /** Reads the recipes once; to be called before a series of {@link #of}. */
    public static void refresh() {
        if (byResult != null) return;
        byResult = new HashMap<>();
        for (IRecipe r : ForgeRegistries.RECIPES) add(r.getRecipeOutput(), r);
        for (Map.Entry<ItemStack, ItemStack> e : FurnaceRecipes.instance().getSmeltingList().entrySet()) add(e.getValue(), e);
        Kyrox.LOG.info("Recipes for {} items", byResult.size());
    }

    private static void add(ItemStack result, Object recipe) {
        // Results with own data, such as filled potions, are not simply this item.
        if (!result.isEmpty() && result.getMetadata() != OreDictionary.WILDCARD_VALUE && plain(result))
            byResult.computeIfAbsent(id(result), k -> new ArrayList<>()).add(recipe);
    }

    /** All recipes that make this item. */
    public static List<Craft.Recipe> of(String item) {
        return READ.computeIfAbsent(item, k -> {
            List<Craft.Recipe> out = new ArrayList<>();
            for (Object r : byResult.getOrDefault(k, java.util.Collections.emptyList())) {
                Craft.Recipe read = r instanceof IRecipe ? read((IRecipe) r, k) : smelting((Map.Entry<?, ?>) r, k);
                if (read != null) out.add(read);
            }
            return out;
        });
    }

    private static Craft.Recipe smelting(Map.Entry<?, ?> r, String item) {
        Set<String> in = new LinkedHashSet<>();
        // Some packs melt tools back into ingots; a spare tool must never end up in the oven.
        for (ItemStack s : expand((ItemStack) r.getKey())) if (plain(s) && !s.isItemStackDamageable()) in.add(id(s));
        if (in.isEmpty()) return null;
        return new Craft.Recipe("smelt:" + in.iterator().next() + ">" + item, item, ((ItemStack) r.getValue()).getCount(), Craft.Kind.SMELT, 0,
                java.util.Collections.singletonList(new ArrayList<>(in)));
    }

    private static Craft.Recipe read(IRecipe r, String item) {
        int width = 0;
        List<Ingredient> in = r.getIngredients();
        if (r instanceof IShapedRecipe) {
            IShapedRecipe s = (IShapedRecipe) r;
            if (s.getRecipeWidth() > 3 || s.getRecipeHeight() > 3 || in.size() != s.getRecipeWidth() * s.getRecipeHeight()) return null;
            width = s.getRecipeWidth();
            // CraftTweaker's shapeless recipes share no class with the others.
        } else if (!(r instanceof ShapelessRecipes || r instanceof ShapelessOreRecipe || r.getClass().getSimpleName().equals("MCRecipeShapeless"))
                || in.isEmpty() || in.size() > 9) return null;
        List<List<String>> slots = new ArrayList<>();
        for (Ingredient i : in) {
            Set<String> items = new LinkedHashSet<>();
            for (ItemStack any : i.getMatchingStacks()) for (ItemStack s : expand(any)) if (!s.isEmpty() && plain(s)) items.add(id(s));
            if (items.isEmpty() && !i.apply(ItemStack.EMPTY)) return null;
            slots.add(new ArrayList<>(items));
        }
        return new Craft.Recipe(String.valueOf(r.getRegistryName()), item, r.getRecipeOutput().getCount(), Craft.Kind.GRID, width, slots);
    }
}

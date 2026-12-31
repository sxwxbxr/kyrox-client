package com.sxwxbxr.kyrox;

import com.sxwxbxr.kyrox.core.Order;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import mekanism.api.recipes.CombinerRecipe;
import mekanism.api.recipes.ItemStackChemicalToItemStackRecipe;
import mekanism.api.recipes.ItemStackToChemicalRecipe;
import mekanism.api.recipes.ItemStackToItemStackRecipe;
import mekanism.api.recipes.ingredients.ChemicalStackIngredient;
import mekanism.api.recipes.ingredients.ItemStackIngredient;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.Tags;

/** Every recipe the client knows, for the planner. Belongs to one thread, which does not have to be that of the game. */
public final class Cookbook {
    /** In front of the id of a chemical of Mekanism; its amounts are millibuckets. */
    public static final String CHEMICAL = "chemical:";
    /** Of a recipe for crafting, and where a machine turns an item into a chemical by itself. */
    public static final String HAND = "minecraft:crafting", INSIDE = "";
    /** Of a recipe that fits into the inventory. */
    public static final String POCKET = "kyrox:pocket";

    private final Map<String, List<Recipe<?>>> byResult = new HashMap<>();
    private final Map<String, List<Order.Recipe>> read = new HashMap<>();
    private final HolderLookup.Provider access;
    private final boolean mekanism = ModList.get().isLoaded("mekanism");

    public Cookbook(Collection<RecipeHolder<?>> all, HolderLookup.Provider access) {
        this.access = access;
        for (RecipeHolder<?> h : all) {
            Recipe<?> r = h.value();
            // The same as in the furnace, only slower or for food. Many mods call plain recipes special, so that says nothing.
            if (r.getType() == RecipeType.CAMPFIRE_COOKING || r.getType() == RecipeType.SMOKING) continue;
            try {
                String result = mekanism && Mek.gives(r) != null ? Mek.gives(r) : plain(r.getResultItem(access));
                if (result != null) byResult.computeIfAbsent(result, k -> new ArrayList<>()).add(r);
            } catch (RuntimeException | LinkageError e) {
                // Some mods have recipes without a fixed result, they throw all sorts of things here.
                Kyrox.LOG.debug("Recipe {} cannot be read", h.id(), e);
            }
        }
        Kyrox.LOG.info("Cookbook: ways to {} items", byResult.size());
    }

    /** Things with own data, such as filled potions, are not simply this item. */
    private static String plain(ItemStack s) {
        return s.isEmpty() || !s.getComponentsPatch().isEmpty() ? null : Recipes.id(s);
    }

    public List<Order.Recipe> of(String item) {
        return read.computeIfAbsent(item, k -> {
            List<Order.Recipe> out = new ArrayList<>();
            for (Recipe<?> r : byResult.getOrDefault(k, List.of())) try {
                Order.Recipe one = mekanism && Mek.gives(r) != null ? Mek.read(r, k) : read(r, k);
                if (one != null) out.add(one);
            } catch (RuntimeException | LinkageError e) {
                Kyrox.LOG.debug("Recipe for {} cannot be read", k, e);
            }
            return out;
        });
    }

    private static String kind(Recipe<?> r) {
        ResourceLocation type = BuiltInRegistries.RECIPE_TYPE.getKey(r.getType());
        return r instanceof CraftingRecipe ? r.canCraftInDimensions(2, 2) ? POCKET : HAND : type == null ? "unknown" : type.toString();
    }

    // shortcut: tools that a recipe gives back count as used up, look at getRemainingItems when the steps are carried out.
    private Order.Recipe read(Recipe<?> r, String item) {
        Map<List<String>, Integer> in = new LinkedHashMap<>();
        for (Ingredient i : r.getIngredients()) {
            if (i.isEmpty()) continue;
            List<String> items = items(List.of(i.getItems()));
            if (items.isEmpty()) return null;
            in.merge(items, 1, Integer::sum);
        }
        return in.isEmpty() ? null : recipe(item, r.getResultItem(access).getCount(), kind(r), in);
    }

    private static Order.Recipe recipe(String item, int count, String kind, Map<List<String>, Integer> in) {
        List<Order.Input> all = new ArrayList<>();
        in.forEach((items, n) -> all.add(new Order.Input(items, n)));
        return new Order.Recipe(item, count, kind, all);
    }

    private static List<String> items(List<ItemStack> stacks) {
        Set<String> out = new LinkedHashSet<>();
        for (ItemStack s : stacks) if (plain(s) != null) out.add(plain(s));
        return List.copyOf(out);
    }

    /** Own class, so that nothing of a missing mod is loaded. */
    private static final class Mek {
        /** Of machines that use a chemical all the time it is this many ticks. */
        private static final int TICKS = 200;

        /** @return what comes out, null for a recipe that is not one of these */
        static String gives(Recipe<?> r) {
            if (r instanceof ItemStackToChemicalRecipe c) return kind(r).equals("mekanism:chemical_conversion") ? CHEMICAL + c.getOutputDefinition().getFirst().getTypeRegistryName() : null;
            ItemStack out = result(r);
            return out == null ? null : plain(out);
        }

        private static ItemStack result(Recipe<?> r) {
            return r instanceof ItemStackToItemStackRecipe i ? i.getOutputDefinition().getFirst() : r instanceof ItemStackChemicalToItemStackRecipe c ? c.getOutputDefinition().getFirst()
                    : r instanceof CombinerRecipe c ? c.getOutputDefinition().getFirst() : null;
        }

        static Order.Recipe read(Recipe<?> r, String item) {
            Map<List<String>, Integer> in = new LinkedHashMap<>();
            if (r instanceof ItemStackToChemicalRecipe c) {
                add(in, c.getInput());
                return whole(in) ? recipe(item, (int) c.getOutputDefinition().getFirst().getAmount(), INSIDE, in) : null;
            }
            if (r instanceof ItemStackToItemStackRecipe i) add(in, i.getInput());
            if (r instanceof CombinerRecipe c) {
                add(in, c.getMainInput());
                add(in, c.getExtraInput());
            }
            if (r instanceof ItemStackChemicalToItemStackRecipe c) {
                add(in, c.getItemInput());
                add(in, c.getChemicalInput(), c.perTickUsage() ? TICKS : 1);
            }
            String kind = kind(r);
            return whole(in) ? recipe(item, result(r).getCount(), kind.equals("mekanism:smelting") ? "minecraft:smelting" : kind, in) : null;
        }

        private static boolean whole(Map<List<String>, Integer> in) {
            return !in.isEmpty() && !in.containsKey(List.<String>of());
        }

        private static void add(Map<List<String>, Integer> in, ItemStackIngredient i) {
            List<ItemStack> all = i.getRepresentations();
            in.merge(items(all), all.isEmpty() ? 1 : all.getFirst().getCount(), Integer::sum);
        }

        private static void add(Map<List<String>, Integer> in, ChemicalStackIngredient i, int times) {
            in.merge(i.getRepresentations().stream().map(c -> CHEMICAL + c.getTypeRegistryName()).distinct().toList(), (int) i.amount() * times, Integer::sum);
        }
    }

    /** What it costs to gather something in the world, 0 when it is made. */
    public static double natural(String item) {
        if (item.startsWith(CHEMICAL)) return 0;
        ItemStack s = BuiltInRegistries.ITEM.get(ResourceLocation.parse(item)).getDefaultInstance();
        boolean game = item.startsWith("minecraft:");
        // Nobody finds steel. Dearer than two machines that are not there yet, so the plan rather tells how to make it.
        if (!game && s.is(Tags.Items.STORAGE_BLOCKS)) return 20000;
        if (!game && any(s, MADE)) return 2000;
        // Wood and stone of mods mostly grow in other dimensions, their ores do not.
        if (any(s, LAND) || s.is(Items.CLAY_BALL)) return !game ? 300 : s.is(Items.OAK_LOG) ? 9 : 10;
        double cost = any(s, RAW) ? 10 : any(s, DROPS) ? 25 : any(s, RARE) || item.equals("ae2:sky_stone_block") ? 40
                // Breaking it gives the raw material and not the ore.
                : s.is(Tags.Items.ORES) ? 80 : 0;
        return game ? cost : cost * 1.5;
    }

    private static final List<TagKey<Item>> MADE = List.of(Tags.Items.INGOTS, Tags.Items.DUSTS, Tags.Items.NUGGETS);
    private static final List<TagKey<Item>> LAND = List.of(ItemTags.LOGS, Tags.Items.COBBLESTONES, Tags.Items.STONES, Tags.Items.SANDS, Tags.Items.GRAVELS, Tags.Items.CROPS, ItemTags.DIRT);
    private static final List<TagKey<Item>> RAW = List.of(Tags.Items.RAW_MATERIALS, ItemTags.COALS, Tags.Items.DUSTS_REDSTONE);
    private static final List<TagKey<Item>> DROPS = List.of(Tags.Items.LEATHERS, Tags.Items.STRINGS, Tags.Items.BONES, Tags.Items.FEATHERS, Tags.Items.GUNPOWDERS, Tags.Items.SLIMEBALLS);
    private static final List<TagKey<Item>> RARE = List.of(Tags.Items.GEMS, Tags.Items.DUSTS_GLOWSTONE, Tags.Items.OBSIDIANS, Tags.Items.RODS_BLAZE, Tags.Items.ENDER_PEARLS);

    private static boolean any(ItemStack s, List<TagKey<Item>> tags) {
        return tags.stream().anyMatch(s::is);
    }
}

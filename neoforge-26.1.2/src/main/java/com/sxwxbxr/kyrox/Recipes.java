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
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeMap;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.display.FurnaceRecipeDisplay;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapedCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.ShapelessCraftingRecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RecipesReceivedEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Recipes the server has told the client: all of them when a mod there asks for that (JEI does), else the unlocked ones of the recipe book. */
public final class Recipes {
    private record Raw(String id, RecipeDisplay display) {}

    private static RecipeMap sent = RecipeMap.EMPTY;
    private static Map<String, List<Raw>> byResult;
    private static final Map<String, List<Craft.Recipe>> READ = new HashMap<>();
    private static int known;

    private Recipes() {}

    static void listen() {
        NeoForge.EVENT_BUS.addListener(RecipesReceivedEvent.class, e -> {
            sent = e.getRecipeMap();
            byResult = null;
        });
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, e -> {
            sent = RecipeMap.EMPTY;
            byResult = null;
        });
    }

    public static String id(ItemStack s) {
        return BuiltInRegistries.ITEM.getKey(s.getItem()).toString();
    }

    /** Reads new recipes; to be called before a series of {@link #of}. */
    public static void refresh(LocalPlayer p) {
        boolean all = !sent.byType(RecipeType.CRAFTING).isEmpty();
        int now = all ? -1 : p.getRecipeBook().getCollections().stream().mapToInt(c -> c.getRecipes().size()).sum();
        if (byResult != null && now == known) return;
        known = now;
        byResult = new HashMap<>();
        READ.clear();
        ContextMap context = SlotDisplayContext.fromLevel(p.level());
        if (all) sent.values().forEach(h -> {
            var type = h.value().getType();
            if (type != RecipeType.CRAFTING && type != RecipeType.SMELTING && type != RecipeType.BLASTING) return;
            for (RecipeDisplay d : h.value().display()) add(h.id().identifier().toString(), d, context);
        });
        else p.getRecipeBook().getCollections().forEach(c -> c.getRecipes().forEach(r -> add("book " + r.id().index(), r.display(), context)));
        Kyrox.LOG.info("Recipes for {} items, from {}", byResult.size(), all ? "the server" : "the recipe book");
    }

    private static void add(String id, RecipeDisplay d, ContextMap context) {
        ItemStack result = d.result().resolveForFirstStack(context);
        // Results with own data, such as filled potions, are not simply this item.
        if (!result.isEmpty() && result.getComponentsPatch().isEmpty()) byResult.computeIfAbsent(id(result), k -> new ArrayList<>()).add(new Raw(id, d));
    }

    /** All recipes that make this item. */
    public static List<Craft.Recipe> of(LocalPlayer p, String item) {
        return READ.computeIfAbsent(item, k -> {
            ContextMap context = SlotDisplayContext.fromLevel(p.level());
            List<Craft.Recipe> out = new ArrayList<>();
            for (Raw r : byResult.getOrDefault(k, List.of())) {
                Craft.Recipe read = read(r, k, context);
                if (read != null) out.add(read);
            }
            return out;
        });
    }

    private static Craft.Recipe read(Raw r, String item, ContextMap context) {
        int count = r.display.result().resolveForFirstStack(context).getCount();
        Craft.Kind kind = Craft.Kind.GRID;
        int width = 0;
        List<SlotDisplay> in;
        switch (r.display) {
            case ShapedCraftingRecipeDisplay s when s.width() <= 3 && s.height() <= 3 -> {
                in = s.ingredients();
                width = s.width();
            }
            case ShapelessCraftingRecipeDisplay s when s.ingredients().size() <= 9 -> in = s.ingredients();
            case FurnaceRecipeDisplay f -> {
                Item station = f.craftingStation().resolveForFirstStack(context).getItem();
                if (station != Items.FURNACE && station != Items.BLAST_FURNACE) return null;
                kind = station == Items.FURNACE ? Craft.Kind.SMELT : Craft.Kind.BLAST;
                in = List.of(f.ingredient());
            }
            default -> {
                return null;
            }
        }
        List<List<String>> slots = new ArrayList<>();
        for (SlotDisplay d : in) {
            Set<String> items = new LinkedHashSet<>();
            for (ItemStack s : d.resolveForStacks(context)) if (!s.isEmpty() && s.getComponentsPatch().isEmpty()) items.add(id(s));
            if (items.isEmpty() && !(d instanceof SlotDisplay.Empty)) return null;
            slots.add(List.copyOf(items));
        }
        return new Craft.Recipe(r.id, item, count, kind, width, slots);
    }
}

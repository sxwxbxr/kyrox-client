package com.sxwxbxr.kyrox.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/** Works out how to make an item from what is there. Items are registry ids. */
public final class Craft {
    public enum Kind { GRID, SMELT, BLAST }

    /** @param width of a shaped recipe, 0 when the order does not matter @param slots allowed items for each place, an empty list is an empty place */
    public record Recipe(String id, String result, int count, Kind kind, int width, List<List<String>> slots) {
        /** Can be made in the inventory without a crafting table. */
        public boolean small() {
            return kind == Kind.GRID && (width == 0 ? slots.size() <= 4 : width <= 2 && slots.size() <= width * 2);
        }
    }

    /** @param items the one to put into each place, null for an empty one */
    public record Step(Recipe recipe, List<String> items, int times) {}

    /** @param bench null when no table is needed @param oven null when nothing is smelted @param fuel item for the oven */
    public record Plan(List<Step> steps, String bench, String oven, String fuel, int fuelCount) {
        /** What has to be taken from the stock before the first step. */
        public Map<String, Integer> required(String target) {
            Map<String, Integer> left = new HashMap<>(), out = new LinkedHashMap<>();
            for (Step s : steps) {
                for (String i : s.items) if (i != null) use(left, out, i, s.times);
                left.merge(s.recipe.result, s.recipe.count * s.times, Integer::sum);
            }
            if (bench != null) use(left, out, bench, 1);
            if (oven != null) use(left, out, oven, 1);
            if (fuel != null) use(left, out, fuel, fuelCount);
            use(left, out, target, 1);
            return out;
        }

        private static void use(Map<String, Integer> left, Map<String, Integer> out, String item, int n) {
            int made = Math.min(left.getOrDefault(item, 0), n);
            left.merge(item, -made, Integer::sum);
            if (n > made) out.merge(item, n - made, Integer::sum);
        }
    }

    /**
     * @param steps how far back intermediate products are made, 0 takes finished materials only
     * @param smelt may use an oven @param makeOven may make one when there is none
     * @param benches items that open a crafting table, the best first @param ovens items that smelt
     * @param fuels burning time in ticks @param wood how much of a kind of wood stays when it is burnt
     */
    public record Rules(int steps, boolean smelt, boolean makeOven, List<String> benches, Map<String, Kind> ovens, Map<String, Integer> fuels, int wood) {}

    public static final String TABLE = "minecraft:crafting_table", FURNACE = "minecraft:furnace";
    /** Enough for every sensible case; stops a search that runs away in a large pack. */
    private static final int BUDGET = 40000;
    private static final int SMELT_TICKS = 200;
    /** Coal burns at least this long, wood never does. */
    private static final int COAL_TICKS = 1600;

    private final Function<String, List<Recipe>> recipes;
    private final Rules rules;
    private int budget;

    private Map<String, Integer> stock;
    private List<Step> steps;
    private Kind oven;
    private boolean bench;

    /** @param recipes all that make an item */
    public Craft(Function<String, List<Recipe>> recipes, Rules rules) {
        this.recipes = recipes;
        this.rules = rules;
    }

    /** @param have what may be used up, reserves already taken off @return null when it cannot be made */
    public Plan plan(String target, Map<String, Integer> have) {
        return plan(target, 1, have);
    }

    public Plan plan(String target, int amount, Map<String, Integer> have) {
        budget = BUDGET;
        List<String> ovens = new ArrayList<>();
        ovens.add(null);
        if (rules.smelt) {
            for (String o : rules.ovens.keySet()) if (have.getOrDefault(o, 0) > 0) ovens.add(o);
            if (ovens.size() == 1 && rules.makeOven) ovens.add(FURNACE);
        }
        List<String> benches = new ArrayList<>();
        benches.add(null);
        for (String b : rules.benches) if (have.getOrDefault(b, 0) > 0) benches.add(b);
        if (benches.size() == 1) benches.add(TABLE);
        // Without smelting before with, without a table before with, and as few steps as possible.
        for (String o : ovens) for (String b : benches) for (int depth = 1; depth <= rules.steps + 1; depth++) {
            Plan p = attempt(target, amount, have, o, b, depth);
            if (p != null) return p;
        }
        return null;
    }

    /**
     * What would be enough, one or two kinds of raw material.
     * @return how much of each goes into it, null when nothing of it helps
     */
    public Map<String, Integer> missing(String target, Map<String, Integer> have, List<String> raw) {
        for (int kinds = 1; kinds <= 2; kinds++) for (int i = 0; i < raw.size(); i++) for (int j = kinds == 1 ? i : i + 1; j < (kinds == 1 ? i + 1 : raw.size()); j++) {
            Map<String, Integer> more = new HashMap<>(have);
            more.merge(raw.get(i), 64, Integer::sum);
            if (kinds == 2) more.merge(raw.get(j), 64, Integer::sum);
            Plan p = plan(target, more);
            if (p == null) continue;
            Map<String, Integer> out = new LinkedHashMap<>(), all = p.required(target);
            for (String s : List.of(raw.get(i), raw.get(j))) if (all.getOrDefault(s, 0) > have.getOrDefault(s, 0)) out.put(s, all.get(s));
            return out;
        }
        return null;
    }

    private Plan attempt(String target, int amount, Map<String, Integer> have, String ovenItem, String benchItem, int depth) {
        stock = new HashMap<>(have);
        steps = new ArrayList<>();
        oven = null;
        bench = false;
        if (benchItem != null && !need(benchItem, 1, depth, new HashSet<>())) return null;
        bench = benchItem != null;
        if (ovenItem != null && !need(ovenItem, 1, depth, new HashSet<>())) return null;
        oven = ovenItem == null ? null : rules.ovens.getOrDefault(ovenItem, Kind.SMELT);
        if (!need(target, amount, depth, new HashSet<>())) return null;
        int smelted = steps.stream().filter(s -> s.recipe.kind != Kind.GRID).mapToInt(s -> s.times).sum();
        String fuel = null;
        int count = 0;
        double best = Double.MAX_VALUE;
        if (smelted > 0) {
            for (Map.Entry<String, Integer> f : rules.fuels.entrySet()) {
                int n = (smelted * SMELT_TICKS + f.getValue() - 1) / f.getValue();
                boolean wood = f.getValue() < COAL_TICKS;
                // Coal comes first, wood is good for handles too.
                double waste = (double) n * f.getValue() - smelted * SMELT_TICKS + (wood ? 1e6 : 0);
                if (n > 64 || stock.getOrDefault(f.getKey(), 0) < n + (wood ? rules.wood : 0) || waste >= best) continue;
                best = waste;
                fuel = f.getKey();
                count = n;
            }
            if (fuel == null) return null;
        }
        boolean large = steps.stream().anyMatch(s -> s.recipe.kind == Kind.GRID && !s.recipe.small());
        return new Plan(steps, large ? benchItem : null, smelted > 0 ? ovenItem : null, fuel, count);
    }

    private boolean need(String item, int n, int depth, Set<String> making) {
        if (--budget < 0) return false;
        int take = Math.min(stock.getOrDefault(item, 0), n);
        if (take == n) {
            stock.merge(item, -n, Integer::sum);
            return true;
        }
        if (depth == 0 || !making.add(item)) return false;
        Map<String, Integer> before = new HashMap<>(stock);
        int length = steps.size(), rest = n - take;
        for (Recipe r : recipes.apply(item)) {
            if (r.kind == Kind.GRID ? !bench && !r.small() : r.kind != oven) continue;
            stock.merge(item, -take, Integer::sum);
            int times = (rest + r.count - 1) / r.count;
            List<String> items = fill(r, times, depth - 1, making);
            if (items != null) {
                steps.add(new Step(r, items, times));
                stock.merge(item, times * r.count - rest, Integer::sum);
                making.remove(item);
                return true;
            }
            stock = new HashMap<>(before);
            while (steps.size() > length) steps.remove(steps.size() - 1);
        }
        making.remove(item);
        return false;
    }

    /** @return the item for each place, or null */
    private List<String> fill(Recipe r, int times, int depth, Set<String> making) {
        String[] out = new String[r.slots.size()];
        Map<List<String>, List<Integer>> groups = new LinkedHashMap<>();
        for (int i = 0; i < out.length; i++) if (!r.slots.get(i).isEmpty()) groups.computeIfAbsent(r.slots.get(i), k -> new ArrayList<>()).add(i);
        for (Map.Entry<List<String>, List<Integer>> g : groups.entrySet()) {
            int all = g.getValue().size() * times;
            List<String> choice = new ArrayList<>(g.getKey());
            choice.sort(Collections.reverseOrder((a, b) -> Integer.compare(stock.getOrDefault(a, 0), stock.getOrDefault(b, 0))));
            if (stock.getOrDefault(choice.get(0), 0) < all && mixed(choice, g.getValue(), times, out)) continue;
            String found = null;
            for (String c : choice) if (need(c, all, depth, making)) {
                found = c;
                break;
            }
            if (found == null) return null;
            for (int i : g.getValue()) out[i] = found;
        }
        return new ArrayList<>(java.util.Arrays.asList(out));
    }

    /** Different kinds from the stock, such as two sorts of planks. */
    private boolean mixed(List<String> choice, List<Integer> places, int times, String[] out) {
        int possible = 0;
        for (String c : choice) possible += stock.getOrDefault(c, 0) / times;
        if (possible < places.size()) return false;
        int at = 0;
        for (String c : choice) while (at < places.size() && stock.getOrDefault(c, 0) >= times) {
            stock.merge(c, -times, Integer::sum);
            out[places.get(at++)] = c;
        }
        return true;
    }
}

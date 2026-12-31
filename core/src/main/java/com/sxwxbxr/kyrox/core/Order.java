package com.sxwxbxr.kyrox.core;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * Plans how to get an amount of an item: what the stock gives, what has to be made in which order, and what is missing.
 * Every item gets its cheapest way, the cheapest first; so what goes into a recipe is always settled before what comes out,
 * and recipes that lead in circles, such as ingot and block, never do.
 */
public final class Order {
    /** @param items any one of them @param n how many for one go */
    public record Input(List<String> items, int n) {}

    /** @param machine what it is made in, see {@link #there} */
    public record Recipe(String result, int count, String machine, List<Input> in) {}

    /** @param made at least as much as is needed @param uses for all goes together @param goes how often the recipe is done */
    public record Step(String result, long made, String machine, Map<String, Long> uses, long goes) {}

    /** @param steps in the order they can be done @param machines that are needed and not there */
    public record Plan(Map<String, Long> taken, List<Step> steps, Map<String, Long> missing, Set<String> machines) {}

    /** What an item costs when nothing makes it, when recipes for it only lead in circles, when it lies in the stock, and a machine that has yet to come. */
    private static final double UNKNOWN = 100, CIRCLE = 300, STOCK = 0.01, NO_MACHINE = 500;
    /** Items looked at for one plan; a large pack has ways from nearly everything to nearly everything. */
    private static final int BUDGET = 20000;

    private final Function<String, List<Recipe>> recipes;
    private final Predicate<String> there;
    private final ToDoubleFunction<String> natural;

    /** @param there a machine of this kind stands ready @param natural what it costs to gather an item in the world, 0 when that is not the way to get it */
    public Order(Function<String, List<Recipe>> recipes, Predicate<String> there, ToDoubleFunction<String> natural) {
        this.recipes = recipes;
        this.there = there;
        this.natural = natural;
    }

    /** What may be used of a stock when some percent of it have to stay. */
    public static int usable(int amount, int percent) {
        return amount - (int) Math.ceil(amount * percent / 100.0);
    }

    /** How much goes into each slot of a machine: the same for all, always enough for whole goes, or a rest stays in every slot. */
    public static int share(long amount, long goes, int slots, int stack) {
        long each = Math.max(1, amount / goes);
        return (int) Math.min((goes + slots - 1) / slots * each, Math.max(1, stack / each) * each);
    }

    /** The same steps, but what leads to the first items comes before all others: they are the tools for the rest. */
    public static List<Step> toolsFirst(List<Step> steps, List<String> tools) {
        List<Step> out = new ArrayList<>();
        for (String t : tools) {
            Set<String> wanted = new HashSet<>(Set.of(t));
            List<Step> way = new ArrayList<>();
            for (int i = steps.size() - 1; i >= 0; i--) if (wanted.contains(steps.get(i).result)) {
                wanted.addAll(steps.get(i).uses.keySet());
                if (!out.contains(steps.get(i))) way.add(0, steps.get(i));
            }
            out.addAll(way);
        }
        for (Step s : steps) if (!out.contains(s)) out.add(s);
        return out;
    }

    /**
     * An infuser turns an item into its chemical by itself, so both become one step with two inputs, the item for the chemical last.
     * What one item gives too much stays in the machine for the next step, which then needs less of it or none at all, but always names it.
     * @param inside the machine of steps that make a chemical
     */
    public static List<Step> infuse(List<Step> steps, String machine, String inside) {
        List<Step> out = new ArrayList<>(steps);
        for (Step c : steps) {
            if (!c.machine.equals(inside) || c.uses.size() != 1) continue;
            List<Step> all = steps.stream().filter(s -> s.uses.containsKey(c.result)).toList();
            String item = c.uses.keySet().iterator().next();
            long each = c.made / c.uses.get(item), sum = 0, given = 0;
            if (all.isEmpty() || each < 1 || all.stream().anyMatch(s -> !s.machine.equals(machine) || s.uses.size() != 2 || s.uses.containsKey(item))) continue;
            for (Step s : all) {
                Map<String, Long> in = new LinkedHashMap<>(s.uses);
                sum += in.remove(c.result);
                long upTo = (sum + each - 1) / each;
                in.put(item, upTo - given);
                given = upTo;
                out.set(out.indexOf(s), new Step(s.result, s.made, s.machine, in, s.goes));
            }
            out.remove(c);
        }
        return out;
    }

    private static final class Way {
        final Recipe recipe;
        final String[] picked;
        int open;
        double cost;

        Way(Recipe recipe) {
            this.recipe = recipe;
            picked = new String[recipe.in.size()];
            open = picked.length;
        }
    }

    private record Use(Way way, int slot) {}

    private record Offer(String item, double cost, Way way) {}

    /** @param have what may be used up, see {@link #usable} */
    public Plan plan(String target, long amount, Map<String, Integer> have) {
        Map<String, List<Recipe>> known = new LinkedHashMap<>();
        ArrayDeque<String> ahead = new ArrayDeque<>(List.of(target));
        known.put(target, List.of());
        while (!ahead.isEmpty()) {
            String item = ahead.poll();
            List<Recipe> all = recipes.apply(item);
            known.put(item, all);
            for (Recipe r : all) for (Input in : r.in) for (String i : in.items) if (known.size() < BUDGET && !known.containsKey(i)) {
                known.put(i, List.of());
                ahead.add(i);
            }
        }
        // The stock counts as nearly free until a plan shows that it holds too little of something.
        Set<String> scarce = new HashSet<>();
        while (true) {
            Plan p = attempt(target, amount, have, known, scarce);
            if (p != null) return p;
        }
    }

    private Plan attempt(String target, long amount, Map<String, Integer> have, Map<String, List<Recipe>> known, Set<String> scarce) {
        Map<String, List<Use>> uses = new HashMap<>();
        PriorityQueue<Offer> offers = new PriorityQueue<>((a, b) -> a.cost != b.cost ? Double.compare(a.cost, b.cost) : a.item.compareTo(b.item));
        known.forEach((item, all) -> {
            double wild = natural.applyAsDouble(item);
            if (have.getOrDefault(item, 0) > 0 && !scarce.contains(item)) offers.add(new Offer(item, STOCK, null));
            else if (wild > 0) offers.add(new Offer(item, wild, null));
            else if (all.isEmpty()) offers.add(new Offer(item, UNKNOWN, null));
            for (Recipe r : all) {
                Way w = new Way(r);
                // Ordered somewhere else: nearly as good as lying in the stock.
                if (w.open == 0) offers.add(new Offer(item, 2 * STOCK, w));
                for (int i = 0; i < r.in.size(); i++) for (String s : new HashSet<>(r.in.get(i).items)) uses.computeIfAbsent(s, k -> new ArrayList<>()).add(new Use(w, i));
            }
        });
        Map<String, Way> chosen = new HashMap<>();
        Map<String, Integer> rank = new HashMap<>();
        List<String> order = new ArrayList<>();
        while (!rank.containsKey(target)) {
            Offer o = offers.poll();
            if (o == null) {
                // Everything left only leads in circles, so the wanted item itself is what is missing.
                offers.add(new Offer(known.keySet().stream().filter(i -> !rank.containsKey(i)).findFirst().orElseThrow(), CIRCLE, null));
                continue;
            }
            if (rank.containsKey(o.item)) continue;
            rank.put(o.item, order.size());
            order.add(o.item);
            chosen.put(o.item, o.way);
            for (Use u : uses.getOrDefault(o.item, List.of())) {
                if (u.way.picked[u.slot] != null) continue;
                Recipe r = u.way.recipe;
                u.way.picked[u.slot] = o.item;
                u.way.cost += o.cost * r.in.get(u.slot).n;
                if (--u.way.open == 0) offers.add(new Offer(r.result, (u.way.cost + 1) / r.count + (there.test(r.machine) ? 0 : NO_MACHINE), u.way));
            }
        }
        // From the wanted item down: by then everything that needs an item has asked for it.
        TreeMap<Integer, Long> wanted = new TreeMap<>(Collections.reverseOrder());
        wanted.put(rank.get(target), amount);
        Map<String, Long> taken = new LinkedHashMap<>(), missing = new LinkedHashMap<>();
        List<Step> steps = new ArrayList<>();
        Set<String> machines = new LinkedHashSet<>();
        int before = scarce.size();
        while (!wanted.isEmpty()) {
            Map.Entry<Integer, Long> e = wanted.pollFirstEntry();
            String item = order.get(e.getKey());
            long rest = e.getValue(), take = Math.min(have.getOrDefault(item, 0), rest);
            if (take > 0) taken.put(item, take);
            rest -= take;
            if (rest == 0) continue;
            if (take > 0 && scarce.add(item)) continue;
            Way w = chosen.get(item);
            if (w == null) {
                missing.put(item, rest);
                continue;
            }
            long times = (rest + w.recipe.count - 1) / w.recipe.count;
            Map<String, Long> in = new LinkedHashMap<>();
            for (int i = 0; i < w.picked.length; i++) in.merge(w.picked[i], times * w.recipe.in.get(i).n, Long::sum);
            in.forEach((k, n) -> wanted.merge(rank.get(k), n, Long::sum));
            steps.add(new Step(item, times * w.recipe.count, w.recipe.machine, in, times));
            if (!there.test(w.recipe.machine)) machines.add(w.recipe.machine);
        }
        if (scarce.size() > before) return null;
        Collections.reverse(steps);
        return new Plan(taken, steps, missing, machines);
    }
}

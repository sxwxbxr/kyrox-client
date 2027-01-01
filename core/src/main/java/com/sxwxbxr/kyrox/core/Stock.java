package com.sxwxbxr.kyrox.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.function.UnaryOperator;

/** What lay in the storage at the last visit: place, item, amount. An id with {@link #OWN} behind it is something of the player's own that nothing may use up. */
public final class Stock {
    /** Enchanted, named, damaged, or with something in it. */
    public static final String OWN = "!";
    private final Map<String, Map<String, Integer>> places = new TreeMap<>();

    public void put(String place, Map<String, Integer> items) {
        places.put(place, new TreeMap<>(items));
    }

    /** What lies at one place. */
    public Map<String, Integer> at(String place) {
        return places.getOrDefault(place, Map.of());
    }

    /** Everything that may be used, of these places together. */
    public Map<String, Integer> total(java.util.Collection<String> some) {
        Map<String, Integer> out = new TreeMap<>();
        for (String place : some) at(place).forEach((id, n) -> {
            if (!id.endsWith(OWN)) out.merge(id, n, Integer::sum);
        });
        return out;
    }

    /** An empty one counts as well. */
    public boolean knows(String place) {
        return places.containsKey(place);
    }

    /** Forgets chests that are gone. */
    public void keep(java.util.function.Predicate<String> there) {
        places.keySet().removeIf(p -> !there.test(p));
    }

    /** @param name shown for an id @return "place · amount name", the largest amounts first; places have no comma in them */
    public List<String> find(String query, UnaryOperator<String> name, int most) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        if (q.isEmpty()) return out;
        record Hit(String text, int amount) {}
        List<Hit> hits = new ArrayList<>();
        places.forEach((place, items) -> items.forEach((key, n) -> {
            String id = key.replace(OWN, ""), shown = name.apply(id) + (key.equals(id) ? "" : " (protected)");
            if (id.contains(q) || shown.toLowerCase(Locale.ROOT).contains(q)) hits.add(new Hit(place + " · " + n + " " + shown.replace(',', ' '), n));
        }));
        hits.stream().sorted(Comparator.comparingInt((Hit h) -> -h.amount)).limit(most).forEach(h -> out.add(h.text));
        return out;
    }

    public Properties save() {
        Properties out = new Properties();
        places.forEach((place, items) -> {
            // An empty one was looked into as well.
            if (items.isEmpty()) out.setProperty(place + "|", "0");
            items.forEach((id, n) -> out.setProperty(place + "|" + id, String.valueOf(n)));
        });
        return out;
    }

    public void load(Properties in) {
        places.clear();
        for (String key : in.stringPropertyNames()) {
            int bar = key.indexOf('|');
            if (bar < 0 || !in.getProperty(key).matches("\\d{1,9}")) continue;
            var items = places.computeIfAbsent(key.substring(0, bar), k -> new TreeMap<>());
            if (bar < key.length() - 1) items.put(key.substring(bar + 1), Integer.parseInt(in.getProperty(key)));
        }
    }
}

package com.sxwxbxr.kyrox.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.function.UnaryOperator;

/** What lay in the storage at the last visit: place, item, amount. */
public final class Stock {
    private final Map<String, Map<String, Integer>> places = new TreeMap<>();

    public void put(String place, Map<String, Integer> items) {
        if (items.isEmpty()) places.remove(place);
        else places.put(place, new TreeMap<>(items));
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
        places.forEach((place, items) -> items.forEach((id, n) -> {
            String shown = name.apply(id);
            if (id.contains(q) || shown.toLowerCase(Locale.ROOT).contains(q)) hits.add(new Hit(place + " · " + n + " " + shown.replace(',', ' '), n));
        }));
        hits.stream().sorted(Comparator.comparingInt((Hit h) -> -h.amount)).limit(most).forEach(h -> out.add(h.text));
        return out;
    }

    public Properties save() {
        Properties out = new Properties();
        places.forEach((place, items) -> items.forEach((id, n) -> out.setProperty(place + "|" + id, String.valueOf(n))));
        return out;
    }

    public void load(Properties in) {
        places.clear();
        for (String key : in.stringPropertyNames()) {
            int bar = key.indexOf('|');
            if (bar < 0 || !in.getProperty(key).matches("\\d{1,9}")) continue;
            places.computeIfAbsent(key.substring(0, bar), k -> new TreeMap<>()).put(key.substring(bar + 1), Integer.parseInt(in.getProperty(key)));
        }
    }
}

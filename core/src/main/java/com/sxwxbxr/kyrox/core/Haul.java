package com.sxwxbxr.kyrox.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** What really came into the inventory during a run: with Fortune, without what was put down again, eaten or fetched from a chest. */
public final class Haul {
    /** @param id empty for everything of little worth together */
    public static final class Line {
        public final String id;
        public final int count;

        Line(String id, int count) {
            this.id = id;
            this.count = count;
        }

        @Override public String toString() {
            return count + " " + id;
        }
    }

    /** The most precious first, by a part of the name. */
    private static final String[] WORTH = {"unobtainium", "vibranium", "allthemodium", "ancient_debris", "netherite", "diamond", "emerald"};

    private final Map<String, Integer> got = new HashMap<>();
    private final Map<String, Map<String, Integer>> bags = new HashMap<>();
    private Map<String, Integer> before;
    private boolean busy;

    public void clear() {
        got.clear();
        bags.clear();
        before = null;
        busy = false;
    }

    /** Every tick. @param now everything the player carries @param busy a window is open or something is made, then things also move for other reasons */
    public void look(Map<String, Integer> now, boolean busy) {
        // All of it at once is death, which takes nothing away from what was gathered.
        if (before != null && !this.busy && !now.isEmpty()) {
            grown(before, now);
        }
        before = now;
        this.busy = busy;
    }

    private void grown(Map<String, Integer> from, Map<String, Integer> to) {
        Set<String> all = new HashSet<>(to.keySet());
        all.addAll(from.keySet());
        for (String id : all) got.merge(id, to.getOrDefault(id, 0) - from.getOrDefault(id, 0), Integer::sum);
    }

    /** What a worn backpack holds. Its upgrades fill it without the inventory. @param moved a window was open since the last time, so this is only a new beginning */
    public void bag(String bag, Map<String, Integer> now, boolean moved) {
        Map<String, Integer> last = bags.put(bag, now);
        if (last != null && !moved) grown(last, now);
    }

    /** The server says that the player has picked something up. Otherwise the inventory shows it. */
    public void picked(String id, int n) {
        if (busy) got.merge(id, n, Integer::sum);
    }

    public int total() {
        return got.values().stream().filter(n -> n > 0).mapToInt(n -> n).sum();
    }

    /** @param ore what comes out of an ore @param rubble stone and dirt, one line at the end */
    public List<Line> lines(Predicate<String> ore, Predicate<String> rubble) {
        List<Line> out = new ArrayList<>();
        int rest = 0;
        for (Map.Entry<String, Integer> e : got.entrySet()) {
            if (e.getValue() <= 0) continue;
            if (rubble.test(e.getKey())) rest += e.getValue();
            else out.add(new Line(e.getKey(), e.getValue()));
        }
        out.sort(Comparator.<Line>comparingInt(l -> rank(l.id, ore)).thenComparing(l -> -l.count).thenComparing(l -> l.id));
        if (rest > 0) out.add(new Line("", rest));
        return Collections.unmodifiableList(out);
    }

    private static int rank(String id, Predicate<String> ore) {
        if (!ore.test(id)) return WORTH.length + 1;
        for (int i = 0; i < WORTH.length; i++) if (id.contains(WORTH[i])) return i;
        return WORTH.length;
    }
}

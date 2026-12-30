package com.sxwxbxr.kyrox.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.ToIntFunction;

/** The quickest way on foot to an enemy or away from it, through a few blocks where that is shorter. Cells are relative to the one with the feet. */
public final class Way {
    private static final int WALK = 5, LONGEST = 200, RADIUS = 14, FAR = 28, DROP = 3, BUDGET = 4000;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private Way() {}

    public interface Cells {
        /** Ticks to dig this block away, 0 when it is open, -1 when it has to stay. */
        int ticks(int x, int y, int z);

        /** Carries somebody who stands on it. */
        boolean floor(int x, int y, int z);

        /** Here the way ends. */
        boolean goal(int x, int y, int z);
    }

    /** Next cell for the feet and what has to go first, from the top. */
    public record Step(int x, int y, int z, List<int[]> dig) {}

    private record Node(int x, int y, int z, int cost, Step step, Node before) {}

    /** @param tx,ty,tz cell of the enemy @return the first step, null when there is no way or it takes too long */
    public static Step next(Cells c, int tx, int ty, int tz) {
        // On its edge the enemy may still be out of reach: to the middle, not on to the next cell and back.
        if (c.goal(0, 0, 0)) return new Step(0, 0, 0, List.of());
        List<Step> way = search(c, n -> WALK * (Math.abs(tx - n.x) + Math.abs(tz - n.z)), RADIUS);
        return way == null ? null : way.get(0);
    }

    /** The whole way to the nearest place that counts as an end, null when there is none. */
    public static List<Step> away(Cells c) {
        return search(c, n -> 0, FAR);
    }

    private static List<Step> search(Cells c, ToIntFunction<Node> left, int radius) {
        PriorityQueue<Node> queue = new PriorityQueue<>(Comparator.comparingInt((Node n) -> n.cost + left.applyAsInt(n)));
        Map<Integer, Integer> best = new HashMap<>();
        queue.add(new Node(0, 0, 0, 0, null, null));
        best.put(key(0, 0, 0), 0);
        for (int seen = 0; seen < BUDGET && !queue.isEmpty(); seen++) {
            Node at = queue.poll();
            if (at.cost > best.get(key(at.x, at.y, at.z))) continue;
            if (at.before != null && c.goal(at.x, at.y, at.z)) {
                LinkedList<Step> way = new LinkedList<>();
                for (Node n = at; n.before != null; n = n.before) way.addFirst(n.step);
                return way;
            }
            for (int[] s : SIDES) for (int dy = 1; dy >= -DROP; dy--) {
                int x = at.x + s[0], y = at.y + dy, z = at.z + s[1];
                if (Math.abs(x) > radius || Math.abs(y) > radius || Math.abs(z) > radius || !c.floor(x, y - 1, z)) continue;
                List<int[]> dig = new ArrayList<>();
                int ticks = dy > 0 ? clear(c, at.x, at.y + 2, at.z, dig) : 0;
                for (int h = Math.max(y, at.y) + 1; h >= y && ticks >= 0; h--) {
                    int more = clear(c, x, h, z, dig);
                    ticks = more < 0 ? -1 : ticks + more;
                }
                int cost = at.cost + WALK + ticks;
                if (ticks < 0 || cost > LONGEST || cost >= best.getOrDefault(key(x, y, z), Integer.MAX_VALUE)) continue;
                best.put(key(x, y, z), cost);
                queue.add(new Node(x, y, z, cost, new Step(x, y, z, dig), at));
            }
        }
        return null;
    }

    private static int clear(Cells c, int x, int y, int z, List<int[]> dig) {
        int ticks = c.ticks(x, y, z);
        if (ticks > 0) dig.add(new int[] {x, y, z});
        return ticks;
    }

    private static int key(int x, int y, int z) {
        return ((x + 32) * 64 + y + 32) * 64 + z + 32;
    }
}

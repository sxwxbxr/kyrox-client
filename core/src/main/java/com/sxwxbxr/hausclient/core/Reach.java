package com.sxwxbxr.hausclient.core;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** Cells around the player that a walker can come from. One bounded search answers for all enemies at once. */
public final class Reach {
    public record Cell(int x, int y, int z) {}

    /** What the search has to know about the world. */
    public interface World {
        /** Neither feet nor head are stopped here: air, water, open doors, but not glass. */
        boolean free(int x, int y, int z);

        /** Something to stand on below, or water, a ladder and the like in the cell itself. */
        boolean carries(int x, int y, int z);
    }

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int DROP = 3;

    private Reach() {}

    /** Searched from the player, so climbing and dropping are mirrored: the enemy walks the other way. @param length longest path in steps */
    public static Set<Cell> from(World w, Cell start, int length) {
        Map<Cell, Integer> steps = new HashMap<>();
        ArrayDeque<Cell> open = new ArrayDeque<>();
        steps.put(start, 0);
        open.add(start);
        while (!open.isEmpty()) {
            Cell c = open.poll();
            int next = steps.get(c) + 1;
            if (next > length) continue;
            for (int[] s : SIDES) {
                int x = c.x + s[0], z = c.z + s[1];
                // The enemy drops from there, stays level, or jumps up one block to here.
                for (int y = c.y + DROP; y >= c.y - 1; y--) {
                    Cell to = new Cell(x, y, z);
                    if (steps.containsKey(to) || !fits(w, to) || !w.carries(x, y, z) || !open(w, c, to)) continue;
                    steps.put(to, next);
                    open.add(to);
                }
            }
            for (int dy = -1; dy <= 1; dy += 2) {
                Cell to = new Cell(c.x, c.y + dy, c.z);
                if (steps.containsKey(to) || !fits(w, to) || !w.carries(to.x, to.y, to.z)) continue;
                steps.put(to, next);
                open.add(to);
            }
        }
        return steps.keySet();
    }

    private static boolean fits(World w, Cell c) {
        return w.free(c.x, c.y, c.z) && w.free(c.x, c.y + 1, c.z);
    }

    /** The column between both heights has to be free above the lower one. */
    private static boolean open(World w, Cell a, Cell b) {
        Cell low = a.y < b.y ? a : b, high = low == a ? b : a;
        for (int y = low.y + 2; y <= high.y + 1; y++) if (!w.free(low.x, y, low.z)) return false;
        return true;
    }
}

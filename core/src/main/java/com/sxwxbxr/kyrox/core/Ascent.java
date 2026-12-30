package com.sxwxbxr.kyrox.core;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** The way from under water to the nearest air. Cells are relative to the one with the eyes, the body reaches one further down. */
public final class Ascent {
    private static final int SIDE = 10, UP = 24, DOWN = 3, BUDGET = 4000;
    private static final int[][] WAYS = {{0, 1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, -1, 0}};

    private Ascent() {}

    public interface Cells {
        /** Nothing solid or deadly. */
        boolean open(int x, int y, int z);

        /** Open and without any fluid. */
        boolean air(int x, int y, int z);
    }

    /** @return the first cell on the shortest way, null when there is none */
    public static int[] next(Cells c) {
        ArrayDeque<int[][]> queue = new ArrayDeque<>();
        Set<Integer> seen = new HashSet<>();
        queue.add(new int[][] {{0, 0, 0}, null});
        seen.add(0);
        while (!queue.isEmpty() && seen.size() < BUDGET) {
            int[][] at = queue.poll();
            for (int[] w : WAYS) {
                int x = at[0][0] + w[0], y = at[0][1] + w[1], z = at[0][2] + w[2];
                if (Math.abs(x) > SIDE || Math.abs(z) > SIDE || y > UP || y < -DOWN || !seen.add((x * 64 + y) * 64 + z)) continue;
                if (!c.open(x, y, z) || !c.open(x, y - 1, z)) continue;
                int[] cell = {x, y, z}, first = at[1] == null ? cell : at[1];
                if (c.air(x, y, z)) return first;
                queue.add(new int[][] {cell, first});
            }
        }
        return null;
    }
}

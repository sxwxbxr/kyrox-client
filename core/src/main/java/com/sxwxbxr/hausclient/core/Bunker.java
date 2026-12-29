package com.sxwxbxr.hausclient.core;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/** Block positions, relative to the feet, that close a one by one shelter. */
public final class Bunker {
    public record Pos(int x, int y, int z) {
        Pos add(int dx, int dy, int dz) {
            return new Pos(x + dx, y + dy, z + dz);
        }
    }

    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] FACES = {{0, -1, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}};

    private Bunker() {}

    /**
     * @param solid existing full blocks, which are used as walls
     * @param dx direction to the threat; that side is closed first
     * @return positions in placing order, each touching a solid block at its turn
     */
    public static List<Pos> plan(Predicate<Pos> solid, double dx, double dz) {
        List<int[]> sides = new ArrayList<>(List.of(SIDES));
        sides.sort(Comparator.comparingDouble(s -> -(s[0] * dx + s[1] * dz)));
        List<Pos> out = new ArrayList<>();
        Set<Pos> placed = new HashSet<>();
        Predicate<Pos> filled = p -> placed.contains(p) || solid.test(p);

        Pos floor = new Pos(0, -1, 0);
        if (!filled.test(floor)) place(floor, floor.add(0, -1, 0), filled, placed, out);
        for (int[] s : sides) wall(s, filled, placed, out);
        Pos roof = new Pos(0, 2, 0);
        if (!filled.test(roof)) place(roof, new Pos(sides.get(0)[0], 2, sides.get(0)[1]), filled, placed, out);
        return out;
    }

    private static void wall(int[] s, Predicate<Pos> filled, Set<Pos> placed, List<Pos> out) {
        for (int y = 0; y < 2; y++) {
            Pos p = new Pos(s[0], y, s[1]);
            if (!filled.test(p)) place(p, p.add(0, -1, 0), filled, placed, out);
        }
    }

    private static void place(Pos p, Pos support, Predicate<Pos> filled, Set<Pos> placed, List<Pos> out) {
        if (!touches(p, filled)) {
            out.add(support);
            placed.add(support);
        }
        out.add(p);
        placed.add(p);
    }

    private static boolean touches(Pos p, Predicate<Pos> filled) {
        for (int[] f : FACES) if (filled.test(p.add(f[0], f[1], f[2]))) return true;
        return false;
    }
}

package com.sxwxbxr.kyrox.core;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/** Everywhere a player gets on foot from some places, without breaking or placing anything. Runs in parts, so that a large base costs no frame. */
public final class Flood {
    public interface Ground {
        /** Nothing in the way of the feet or the head at this block, or only a door that a hand opens. */
        boolean fits(int x, int y, int z);

        /** The feet hold here: ground below, a ladder, or water. */
        boolean holds(int x, int y, int z);

        /** A ladder. */
        boolean climbs(int x, int y, int z);

        /** A place outside to work from. */
        boolean exit(int x, int y, int z);
    }

    private static final int FALL = 3;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    private final Ground ground;
    private final Zone limit;
    private final Set<Long> seen = new HashSet<>();
    private final ArrayDeque<int[]> open = new ArrayDeque<>();
    private int[] exit;

    /** @param limit nothing beyond it is looked at */
    public Flood(Ground ground, Zone limit) {
        this.ground = ground;
        this.limit = limit;
    }

    public void from(int x, int y, int z) {
        if (stands(x, y, z)) add(x, y, z);
    }

    /** @return whether everything is done */
    public boolean step(int places) {
        for (; places > 0 && !open.isEmpty(); places--) {
            int[] at = open.poll();
            int x = at[0], y = at[1], z = at[2];
            if (exit == null && ground.exit(x, y, z)) exit = at;
            if (ground.climbs(x, y, z) && stands(x, y + 1, z)) add(x, y + 1, z);
            if (ground.climbs(x, y - 1, z) && stands(x, y - 1, z)) add(x, y - 1, z);
            for (int[] side : SIDES) {
                int nx = x + side[0], nz = z + side[1];
                if (walks(nx, y, nz)) {
                    for (int down = 0; down <= FALL && ground.fits(nx, y - down, nz); down++) if (ground.holds(nx, y - down, nz)) {
                        add(nx, y - down, nz);
                        break;
                    }
                } else if (ground.fits(x, y + 2, z) && stands(nx, y + 1, nz)) add(nx, y + 1, nz);
            }
        }
        return open.isEmpty();
    }

    private boolean walks(int x, int y, int z) {
        return ground.fits(x, y, z) && ground.fits(x, y + 1, z);
    }

    private boolean stands(int x, int y, int z) {
        return walks(x, y, z) && ground.holds(x, y, z);
    }

    private void add(int x, int y, int z) {
        if (limit.contains(x, y, z) && seen.add(key(x, y, z))) open.add(new int[] {x, y, z});
    }

    /** The first one on the way, null without one. */
    public int[] exit() {
        return exit;
    }

    public boolean reached(int x, int y, int z) {
        return seen.contains(key(x, y, z));
    }

    /** Whether a player gets near enough to use the block there. */
    public boolean beside(int x, int y, int z) {
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = -3; dy <= 1; dy++) if (reached(x + dx, y + dy, z + dz)) return true;
        return false;
    }

    public int size() {
        return seen.size();
    }

    private long key(int x, int y, int z) {
        long wide = limit.x2() - limit.x1() + 1, deep = limit.z2() - limit.z1() + 1;
        return limit.contains(x, y, z) ? ((y - limit.y1()) * deep + (z - limit.z1())) * wide + (x - limit.x1()) : -1;
    }
}

package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class WayTest {
    /** Rock with a tunnel along x from 0 to 3; the enemy stands at the given place in a hole of its own. */
    private static Way.Cells rock(int tx, int ty, int tz, int hardness) {
        return new Way.Cells() {
            @Override public int ticks(int x, int y, int z) {
                boolean tunnel = z == 0 && x >= 0 && x <= 3 && (y == 0 || y == 1);
                boolean hole = x == tx && z == tz && (y == ty || y == ty + 1);
                return tunnel || hole ? 0 : hardness;
            }

            @Override public boolean floor(int x, int y, int z) {
                return ticks(x, y, z) != 0;
            }

            @Override public boolean goal(int x, int y, int z) {
                return x == tx && y == ty && z == tz;
            }
        };
    }

    @Test void walksWhereItIsOpen() {
        Way.Step s = Way.next(rock(3, 0, 0, -1), 3, 0, 0);
        assertEquals(1, s.x());
        assertTrue(s.dig().isEmpty());
    }

    @Test void staysWhereTheWayEnds() {
        Way.Step s = Way.next(rock(0, 0, 0, -1), 0, 0, 0);
        assertEquals(0, s.x());
        assertTrue(s.dig().isEmpty());
    }

    @Test void staysOutOfRockThatMustStay() {
        assertNull(Way.next(rock(6, 0, 0, -1), 6, 0, 0));
    }

    @Test void digsThroughAFewBlocksButNotThroughAMountain() {
        assertNotNull(Way.next(rock(6, 0, 0, 10), 6, 0, 0));
        assertNull(Way.next(rock(6, 0, 0, 60), 6, 0, 0));
    }

    @Test void aStepUpNeedsRoomAboveTheHead() {
        Way.Step s = Way.next(rock(0, 1, 1, 10), 0, 1, 1);
        assertEquals(1, s.y());
        assertArrayEquals(new int[] {0, 2, 0}, s.dig().get(0));
    }

    @Test void theWayOutEndsBehindTheCorner() {
        // Along x to 10, there around the corner along z.
        Way.Cells tunnel = new Way.Cells() {
            @Override public int ticks(int x, int y, int z) {
                return (y == 0 || y == 1) && (z == 0 && x >= -1 && x <= 10 || x == 10 && z >= 0 && z <= 5) ? 0 : -1;
            }

            @Override public boolean floor(int x, int y, int z) {
                return ticks(x, y, z) != 0;
            }

            @Override public boolean goal(int x, int y, int z) {
                return z >= 2;
            }
        };
        var way = Way.away(tunnel);
        assertEquals(12, way.size());
        assertEquals(1, way.get(0).x());
        assertEquals(2, way.get(11).z());
    }
}

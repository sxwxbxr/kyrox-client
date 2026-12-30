package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Set;
import org.junit.jupiter.api.Test;

class AscentTest {
    /** @param open cells as "x y z", @param air those of them without water */
    private static int[] next(Set<String> open, Set<String> air) {
        return Ascent.next(new Ascent.Cells() {
            @Override public boolean open(int x, int y, int z) { return open.contains(x + " " + y + " " + z); }
            @Override public boolean air(int x, int y, int z) { return air.contains(x + " " + y + " " + z); }
        });
    }

    @Test void straightUp() {
        assertArrayEquals(new int[] {0, 1, 0}, next(Set.of("0 -1 0", "0 0 0", "0 1 0", "0 2 0"), Set.of("0 2 0")));
    }

    @Test void aroundACeiling() {
        assertArrayEquals(new int[] {1, 0, 0}, next(Set.of("0 -1 0", "0 0 0", "1 -1 0", "1 0 0", "1 1 0", "1 2 0"), Set.of("1 2 0")));
    }

    @Test void theBodyNeedsRoomToo() {
        assertNull(next(Set.of("0 -1 0", "0 0 0", "1 0 0"), Set.of("1 0 0")));
        assertNull(next(Set.of("0 -1 0", "0 0 0"), Set.of()));
    }
}

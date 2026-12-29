package com.sxwxbxr.hausclient.core;

import static org.junit.jupiter.api.Assertions.*;

import com.sxwxbxr.hausclient.core.Bunker.Pos;
import java.util.*;
import java.util.function.Predicate;
import org.junit.jupiter.api.Test;

class BunkerTest {
    /** Every block touches something solid at its turn, none is in the player, and at the end no gap is left. */
    private static List<Pos> check(Predicate<Pos> world, double dx, double dz) {
        List<Pos> plan = Bunker.plan(world, dx, dz);
        Set<Pos> done = new HashSet<>();
        Predicate<Pos> filled = p -> done.contains(p) || world.test(p);
        for (Pos p : plan) {
            assertFalse(p.x() == 0 && p.z() == 0 && (p.y() == 0 || p.y() == 1), "inside the player");
            assertFalse(filled.test(p), "already filled " + p);
            assertTrue(filled.test(p.add(0, -1, 0)) || filled.test(p.add(0, 1, 0)) || filled.test(p.add(1, 0, 0))
                    || filled.test(p.add(-1, 0, 0)) || filled.test(p.add(0, 0, 1)) || filled.test(p.add(0, 0, -1)), "floating " + p);
            done.add(p);
        }
        for (int y = 0; y < 2; y++)
            for (int[] s : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) assertTrue(filled.test(new Pos(s[0], y, s[1])));
        assertTrue(filled.test(new Pos(0, 2, 0)));
        assertTrue(filled.test(new Pos(0, -1, 0)));
        return plan;
    }

    @Test void flatGround() {
        List<Pos> plan = check(p -> p.y() < 0, 0, -1);
        assertEquals(new Pos(0, 0, -1), plan.get(0));
        assertEquals(new Pos(0, 1, -1), plan.get(1));
        assertEquals(10, plan.size(), "8 walls, 1 support, 1 roof");
    }

    @Test void usesWallsAndCeiling() {
        assertEquals(6, check(p -> p.y() < 0 || p.x() == 1 || p.y() == 2, -1, 0).size());
        assertEquals(0, check(p -> p.x() != 0 || p.z() != 0 || p.y() < 0 || p.y() > 1, 1, 0).size());
    }

    @Test void onAPillar() {
        assertEquals(14, check(p -> p.x() == 0 && p.z() == 0 && p.y() < 0, 1, 0).size());
    }
}

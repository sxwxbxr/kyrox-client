package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class FloodTest {
    /** Each text is one floor, lowest first: # wall, D door, L ladder, . air. Below the lowest all is solid, outside of the picture is meadow. */
    private static Flood flood(int x, int y, int z, List<String>... floors) {
        Zone house = new Zone(0, 0, 0, floors[0].get(0).length() - 1, floors.length - 1, floors[0].size() - 1, "w");
        Flood f = new Flood(new Flood.Ground() {
            char at(int x, int y, int z) {
                return y < 0 ? '#' : house.contains(x, y, z) ? floors[y].get(z).charAt(x) : '.';
            }

            @Override public boolean fits(int x, int y, int z) {
                return at(x, y, z) != '#';
            }

            @Override public boolean holds(int x, int y, int z) {
                return !fits(x, y - 1, z) || climbs(x, y, z);
            }

            @Override public boolean climbs(int x, int y, int z) {
                return at(x, y, z) == 'L';
            }

            @Override public boolean exit(int x, int y, int z) {
                return !house.grow(1, 1, 1).contains(x, y, z);
            }
        }, house.grow(5, 2, 2));
        f.from(x, y, z);
        while (!f.step(7)) {}
        return f;
    }

    private static final List<String> SHUT = List.of("#####", "#...#", "#...#", "#####"), DOOR = List.of("#####", "#...D", "#...#", "#####"), ROOF = List.of("#####", "#####", "#####", "#####");

    @Test void leavesThroughTheDoorOnly() {
        assertNull(flood(1, 0, 1, SHUT, SHUT, ROOF).exit());
        Flood f = flood(1, 0, 1, DOOR, DOOR, ROOF);
        assertNotNull(f.exit());
        assertTrue(f.reached(6, 0, 1));
    }

    @Test void aGapOfOneBlockIsNoDoor() {
        assertNull(flood(1, 0, 1, DOOR, SHUT, ROOF).exit());
    }

    @Test void climbsToTheNextStorey() {
        List<String> ladder = List.of("#####", "#L..#", "#...#", "#####"), floor = List.of("#####", "#L###", "#####", "#####");
        Flood f = flood(3, 0, 2, ladder, ladder, floor, ladder, SHUT, ROOF);
        assertTrue(f.reached(3, 3, 2));
        assertNull(f.exit());
        assertFalse(flood(3, 0, 2, SHUT, SHUT, ROOF, SHUT, SHUT, ROOF).reached(3, 3, 2));
    }

    @Test void stepsUpOneBlockNotTwo() {
        List<String> step = List.of("#####", "#.#.#", "#.#.#", "#####");
        assertTrue(flood(1, 0, 1, step, SHUT, SHUT, ROOF).reached(3, 0, 1));
        assertFalse(flood(1, 0, 1, step, step, SHUT, SHUT, ROOF).reached(3, 0, 1));
        assertFalse(flood(1, 0, 1, step, SHUT, ROOF).reached(3, 0, 1));
    }

    @Test void standsBesideWhatItUses() {
        Flood f = flood(1, 0, 1, SHUT, SHUT, ROOF);
        assertTrue(f.beside(4, 1, 1));
        assertFalse(f.beside(9, 1, 1));
    }
}

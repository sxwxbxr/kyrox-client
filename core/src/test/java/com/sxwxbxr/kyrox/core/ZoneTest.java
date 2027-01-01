package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class ZoneTest {
    @Test void oneBoxForEachBunch() {
        var field = new java.util.ArrayList<Zone.Spot>();
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) if (z != 4) field.add(new Zone.Spot(x, 64, z, "overworld"));
        field.add(new Zone.Spot(20, 64, 0, "overworld"));
        assertEquals(java.util.List.of(new Zone(0, 64, 0, 8, 64, 8, "overworld"), new Zone(20, 64, 0, 20, 64, 0, "overworld")), Zone.groups(field));
        assertTrue(Zone.groups(java.util.List.of()).isEmpty());
    }

    @Test void cornersInAnyOrderBelongToIt() {
        Zone z = Zone.between("10 70 -5 overworld", "-3 60 8 overworld");
        assertTrue(z.contains(10, 70, -5) && z.contains(-3, 60, 8) && z.contains(0, 65, 0));
        assertFalse(z.contains(11, 65, 0) || z.contains(0, 59, 0) || z.contains(0, 65, 9));
        assertEquals("14 x 11 x 14", z.size());
    }

    @Test void cornersOnOneFloorTellNoHeight() {
        assertTrue(Zone.between("0 70 0 overworld", "9 72 9 overworld").flat());
        assertFalse(Zone.between("0 70 0 overworld", "9 73 9 overworld").flat());
        assertEquals(new Zone(-1, 62, -1, 10, 94, 10, "overworld"), Zone.between("0 70 0 overworld", "9 70 9 overworld").grow(1, 8, 24));
    }

    @Test void aChestRoomEndsBelowTheNextStorey() {
        for (int top = 70; top <= 72; top++) assertEquals(new Zone(-1, 69, -1, 10, 73, 10, "overworld"), Zone.between("0 70 0 overworld", "9 " + top + " 9 overworld").room());
        assertEquals(76, Zone.between("0 70 0 overworld", "9 75 9 overworld").room().y2());
    }

    @Test void needsTwoCornersInOneDimension() {
        assertNull(Zone.between("", "1 2 3 overworld"));
        assertNull(Zone.between("1 2 x overworld", "1 2 3 overworld"));
        assertNull(Zone.between("1 2 3 the_nether", "1 2 3 overworld"));
    }

    @Test void theSamePlaceInAnotherDimensionIsOutside() {
        Zone z = Zone.between("0 0 0 overworld", "9 9 9 overworld");
        assertTrue(z.contains(Zone.Spot.read("5 5 5 overworld")));
        assertFalse(z.contains(Zone.Spot.read("5 5 5 the_nether")));
    }

    @Test void overlapsWhereOneBlockBelongsToBoth() {
        Zone z = Zone.between("0 0 0 overworld", "9 9 9 overworld");
        assertTrue(z.overlaps(Zone.between("9 9 9 overworld", "20 20 20 overworld")));
        assertTrue(z.overlaps(Zone.between("-5 4 4 overworld", "20 5 5 overworld")));
        assertFalse(z.overlaps(Zone.between("10 0 0 overworld", "20 9 9 overworld")));
        assertFalse(z.overlaps(Zone.between("0 0 0 the_nether", "9 9 9 the_nether")));
        assertEquals(1000, z.blocks());
    }

    @Test void coordinatesWrittenByHand() {
        assertEquals("100 64 -200 overworld", Zone.Spot.typed(" 100, 64,-200", "overworld").toString());
        assertEquals("1 2 3 the_nether", Zone.Spot.typed("1 2 3 the_nether", "overworld").toString());
        assertNull(Zone.Spot.typed("100 -200", "overworld"));
        assertNull(Zone.Spot.typed("", "overworld"));
    }

    @Test void aSpotIsStoredAsItIsRead() {
        assertEquals("-4 64 12 overworld", Zone.Spot.read(" -4  64 12 overworld ").toString());
    }
}

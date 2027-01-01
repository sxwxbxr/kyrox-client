package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

class HaulTest {
    private final Haul haul = new Haul();

    private String lines() {
        return haul.lines(id -> id.startsWith("raw_") || id.equals("diamond"), id -> id.equals("cobblestone") || id.equals("dirt")).toString();
    }

    @Test void onlyWhatCameDuringTheRun() {
        haul.look(Map.of("raw_iron", 10, "bread", 5), false);
        haul.look(Map.of("raw_iron", 14, "bread", 4, "diamond", 3), false);
        assertEquals("[3 diamond, 4 raw_iron]", lines());
        assertEquals(7, haul.total());
    }

    @Test void putDownAndPickedUpAgainCountsOnce() {
        haul.look(Map.of("cobblestone", 20), false);
        haul.look(Map.of("cobblestone", 15), false);
        haul.look(Map.of("cobblestone", 20), false);
        assertEquals("[]", lines());
        haul.look(Map.of("cobblestone", 24, "dirt", 2), false);
        assertEquals("[6 ]", lines());
    }

    @Test void aChestTakesAndGivesNothing() {
        haul.look(Map.of("raw_iron", 5), false);
        // The last ones before the window opens still count.
        haul.look(Map.of("raw_iron", 9), true);
        haul.picked("raw_gold", 2);
        haul.look(Map.of("raw_gold", 2, "bread", 32), true);
        haul.look(Map.of("raw_gold", 2, "bread", 32), false);
        haul.picked("raw_gold", 1);
        haul.look(Map.of("raw_gold", 3, "bread", 32), false);
        assertEquals("[4 raw_iron, 3 raw_gold]", lines());
    }

    @Test void aBackpackThatPicksUpByItself() {
        haul.look(Map.of("raw_iron", 30), false);
        haul.bag("a", Map.of("raw_iron", 100), false);
        haul.bag("a", Map.of("raw_iron", 107, "diamond", 2), false);
        // An upgrade moves five from the inventory into it.
        haul.look(Map.of("raw_iron", 25), false);
        haul.bag("a", Map.of("raw_iron", 112, "diamond", 2), false);
        // Stored by hand or by Kyrox.
        haul.look(Map.of("raw_iron", 25), true);
        haul.look(Map.of(), true);
        haul.look(Map.of("stick", 1), false);
        haul.bag("a", Map.of("raw_iron", 137, "diamond", 2), true);
        haul.bag("a", Map.of("raw_iron", 138, "diamond", 2), false);
        assertEquals("[2 diamond, 8 raw_iron]", lines());
    }

    @Test void deathKeepsTheCount() {
        haul.look(Map.of("stick", 1), false);
        haul.look(Map.of("stick", 1, "raw_iron", 64), false);
        haul.look(Map.of(), false);
        assertEquals("[64 raw_iron]", lines());
        haul.clear();
        haul.look(Map.of("raw_iron", 64), false);
        assertEquals("[]", lines());
    }

    @Test void theMostPreciousFirst() {
        haul.look(Map.of(), false);
        haul.look(Map.of("raw_iron", 90, "raw_allthemodium", 1, "diamond", 5, "string", 200, "dirt", 999), false);
        assertEquals("[1 raw_allthemodium, 5 diamond, 90 raw_iron, 200 string, 999 ]", lines());
    }
}

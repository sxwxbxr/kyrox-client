package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FindTest {
    @Test void wordsInAnyOrder() {
        assertTrue(Find.matches("  voll inventar ", "Warnungen Inventar voll"));
        assertFalse(Find.matches("inventar leer", "Warnungen Inventar voll"));
        assertTrue(Find.matches("", "x"));
    }

    @Test void umlauts() {
        assertTrue(Find.matches("muell", "Müll wegwerfen"));
        assertTrue(Find.matches("MÜLL", "Müll wegwerfen"));
        assertTrue(Find.matches("groesse", "Größe"));
    }
}

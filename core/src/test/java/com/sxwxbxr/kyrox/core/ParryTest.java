package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ParryTest {
    private final Parry parry = new Parry();

    private boolean lands(long now, double lead) {
        double next = parry.next(1, now, 1.4);
        return next < lead && (next > 0 || parry.waits(1, now));
    }

    @Test void anOwnBlowFitsOnlyRightAfterTheirs() {
        parry.see(1, 100, false, 1);
        assertTrue(lands(100, 6), "could strike at any moment");
        parry.see(1, 101, true, 1);
        assertEquals(20, parry.next(1, 101, 1.4));
        assertFalse(lands(101, 6));
        for (long t = 102; t <= 116; t++) parry.see(1, t, t < 107, 1);
        assertTrue(lands(116, 6), "the next one comes in five ticks");
    }

    @Test void whoNeverStrikesIsNotWaitedFor() {
        for (long t = 100; t < 108; t++) {
            parry.see(1, t, false, 1);
            assertTrue(lands(t, 6));
        }
        parry.see(1, 108, false, 1);
        assertFalse(lands(108, 6));
    }

    @Test void theWayCounts() {
        parry.see(1, 100, false, 5);
        assertFalse(lands(100, 6));
        for (int i = 1; i < 10; i++) parry.see(1, 100 + i, false, 5 - 0.3 * i);
        assertTrue(lands(109, 6), "runs");
    }

    @Test void fasterOnesAreLearned() {
        parry.see(1, 100, true, 1);
        parry.see(1, 106, false, 1);
        parry.see(1, 112, true, 1);
        assertEquals(12, parry.next(1, 112, 1.4));
    }

    @Test void whoIsGoneDoesNotCount() {
        parry.see(1, 100, false, 1);
        assertEquals(Parry.NEVER, parry.next(1, 105, 1.4));
    }
}

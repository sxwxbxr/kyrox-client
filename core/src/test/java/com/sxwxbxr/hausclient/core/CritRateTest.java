package com.sxwxbxr.hausclient.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class CritRateTest {
    @Test void countsOnlyWhatTheServerShows() {
        CritRate r = new CritRate();
        r.seen(1);
        assertEquals(0, r.share());
        for (int i = 0; i < 20; i++) {
            r.hit(1, i * 10);
            r.seen(2);
            r.seen(1);
        }
        assertTrue(r.share() > 0.99);
        for (int i = 0; i < 3; i++) {
            r.hit(1, 1000 + i * 100);
            r.tick(1000 + i * 100 + 41);
        }
        assertTrue(r.refused());
        assertTrue(r.share() < 0.5);
    }
}

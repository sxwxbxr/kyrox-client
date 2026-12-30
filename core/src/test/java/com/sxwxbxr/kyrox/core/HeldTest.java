package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class HeldTest {
    @Test void runningThatGetsNowhereIsNoticedInHalfASecond() {
        Held h = new Held();
        for (int i = 0; i < 100; i++) h.tick(true, i * 0.1, 0, 0);
        assertFalse(h.held(), "slowed down but moving");
        int needed = 0;
        while (!h.held() && needed < 50) {
            h.tick(true, 9.9, 0, 0);
            needed++;
        }
        assertTrue(needed <= 11, "took " + needed);
        for (int i = 0; i < 39; i++) h.tick(false, 9.9, 0, 0);
        assertTrue(h.held(), "does not alternate while hitting back");
        h.tick(false, 9.9, 0, 0);
        assertFalse(h.held());
        for (int i = 0; i < 100; i++) h.tick(false, 9.9, 0, 0);
        assertFalse(h.held(), "standing on purpose");
    }

    @Test void lossOfThreeSeconds() {
        Held h = new Held();
        h.tick(false, 0, 0, 3);
        h.tick(false, 0, 0, 2);
        assertEquals(5, h.lostLately(), 1e-9);
        assertEquals(2, h.lostLately(1), 1e-9);
        assertEquals(0, h.lostLately(0), 1e-9);
        assertEquals(5, h.lostLately(500), 1e-9);
        for (int i = 0; i < 60; i++) h.tick(false, 0, 0, 0);
        assertEquals(0, h.lostLately(), 1e-9);
    }

    /** @return tick after the pause at which the job is given again, -1 for never */
    static int again(boolean before, boolean after, double step) {
        Resume r = new Resume();
        r.tick(true, before, 0, 0, 0);
        for (int i = 1; i <= 400; i++) if (r.tick(false, after, i * step, 0, 0)) return i;
        return -1;
    }

    @Test void jobIsGivenAgainOnlyWhenItIsLostOrStuck() {
        assertEquals(-1, again(true, true, 0.1), "goes on");
        assertEquals(20, again(true, false, 0), "lost");
        assertEquals(200, again(true, true, 0), "stands still");
        assertEquals(-1, again(false, false, 0), "there was none");
    }
}

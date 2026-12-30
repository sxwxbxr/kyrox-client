package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class PowerTest {
    static final double RESERVE = 0.25;

    /** @param hit health points per second @param charge the same */
    static double run(Power p, double left, double full, double charge, double hit, int ticks) {
        for (int i = 1; i <= ticks; i++) {
            left = Math.min(full, left + charge / 20);
            if (hit > 0 && i % 20 == 0) left = Math.max(0, left - hit);
            p.tick(left, full, RESERVE);
        }
        return left;
    }

    @Test void nothingWithoutSuchArmour() {
        Power p = new Power();
        run(p, 0, 0, 0, 0, 100);
        assertEquals(0, p.extra(RESERVE, 60));
        assertFalse(p.below(RESERVE) || p.runningOut(0.1) || p.swallowed(true) || p.rising());
    }

    @Test void onlyWhatIsAboveTheReserveCounts() {
        Power p = new Power();
        run(p, 100, 100, 0, 0, 100);
        assertEquals(75, p.extra(RESERVE, 60), 1e-9);
        run(p, 20, 100, 0, 0, 100);
        assertEquals(0, p.extra(RESERVE, 60), 1e-9);
        assertTrue(p.below(RESERVE));
    }

    @Test void chargingCountsUntilItStops() {
        Power p = new Power();
        double left = run(p, 30, 100, 4, 0, 60);
        assertEquals(4 / 20.0, p.rate(), 0.02);
        assertEquals(left - 25 + 12, p.extra(RESERVE, 60), 0.5);
        run(p, left, 100, 0, 0, 21);
        assertEquals(0, p.rate(), 1e-9);
        assertEquals(left - 25, p.extra(RESERVE, 60), 1e-9);
    }

    @Test void hitsDoNotHideTheCharging() {
        Power p = new Power();
        run(p, 60, 100, 4, 6, 60);
        assertTrue(p.rising());
        assertTrue(p.swallowed(true));
        assertEquals(4 / 20.0, p.rate(), 0.03);
    }

    @Test void slowUseCountsAgainstIt() {
        Power p = new Power();
        double left = 80;
        for (int i = 0; i < 60; i++) p.tick(left -= 0.1, 100, RESERVE);
        assertEquals(-0.1, p.rate(), 0.01);
        assertTrue(p.extra(RESERVE, 60) < left - 25);
    }

    @Test void runsOutOnlyInAFight() {
        Power p = new Power();
        run(p, 5, 100, 0, 0, 100);
        assertFalse(p.runningOut(0.1), "worn empty all along");
        p.tick(100, 100, RESERVE);
        run(p, 100, 100, 0, 20, 100);
        assertTrue(p.runningOut(0.1));
    }

    @Test void anotherArmourStartsAnew() {
        Power p = new Power();
        run(p, 30, 100, 4, 0, 60);
        p.tick(500, 1000, RESERVE);
        assertEquals(0, p.rate(), 1e-9);
        assertFalse(p.swallowed(true));
        assertTrue(p.swallowed(false), "some of it may have gone in there");
    }
}

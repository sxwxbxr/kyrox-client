package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import com.sxwxbxr.kyrox.core.Dodge.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class DodgeTest {
    static final double SPEED = 0.28;

    @Test void crossesTheLineOfFireAndGainsDistance() {
        Step s = new Dodge(new Random(1)).next(10, 0, SPEED, List.of(new Shooter(0, 0)), List.of(), (x, z) -> true, (x, z) -> false);
        assertTrue(Math.abs(s.dz()) > 0.8);
        assertTrue(s.dx() > 0);
    }

    @Test void coverWinsAndWallsAreAvoided() {
        Step s = new Dodge(new Random(1)).next(10, 0, SPEED, List.of(new Shooter(0, 0)), List.of(), (x, z) -> true, (x, z) -> z > 2.4);
        assertTrue(s.cover() && s.dz() > 0.9);
        s = new Dodge(new Random(1)).next(10, 0, SPEED, List.of(new Shooter(0, 0)), List.of(), (x, z) -> z <= 0, (x, z) -> false);
        assertTrue(s.dz() <= 0);
        assertNull(new Dodge(new Random(1)).next(10, 0, SPEED, List.of(new Shooter(0, 0)), List.of(), (x, z) -> false, (x, z) -> false));
    }

    @Test void picksTheSideThatIsFreeOfArrows() {
        // Arrow passing on the +z side: running there would meet it.
        List<Arrow> arrows = List.of(new Arrow(4, 1.5, 1.5, 0));
        for (int seed = 0; seed < 20; seed++) {
            Step s = new Dodge(new Random(seed)).next(10, 0, SPEED, List.of(new Shooter(0, 0)), arrows, (x, z) -> true, (x, z) -> false);
            assertFalse(Dodge.hit(10, 0, s.dx() * SPEED, s.dz() * SPEED, arrows));
        }
    }

    /** Skeleton on normal difficulty: speed 1.6, uncertainty 6, one shot per 40 ticks (20 draw, 20 pause), 12 blocks away at the start. */
    static double hitRate(boolean dodge, boolean leads) {
        Random r = new Random(42);
        int shots = 0, hits = 0;
        for (int run = 0; run < 2000; run++) {
            double x = 12, z = 0, vx = SPEED, vz = 0;
            Dodge d = new Dodge(r);
            Double[] arrow = null;
            for (int t = 0; t < 160; t++) {
                if (t % 40 == 20 && Math.hypot(x, z) < 40) {
                    double flight = Math.hypot(x, z) / 1.55;
                    double ax = x + (leads ? vx * flight : 0), az = z + (leads ? vz * flight : 0), len = Math.hypot(ax, az);
                    double spread = 0.0172275 * 6;
                    arrow = new Double[] {0.0, 0.0, (ax / len + spread * (r.nextDouble() - r.nextDouble())) * 1.6,
                            (az / len + spread * (r.nextDouble() - r.nextDouble())) * 1.6};
                    shots++;
                }
                double tx = SPEED, tz = 0;
                if (dodge) {
                    List<Arrow> seen = arrow == null ? List.of() : List.of(new Arrow(arrow[0], arrow[1], arrow[2], arrow[3]));
                    Step s = d.next(x, z, SPEED, List.of(new Shooter(0, 0)), seen, (a, b) -> true, (a, b) -> false);
                    tx = s == null ? 0 : s.dx() * SPEED;
                    tz = s == null ? 0 : s.dz() * SPEED;
                }
                // Ground friction: about half of the old speed survives a tick.
                vx = vx * 0.546 + tx * 0.454;
                vz = vz * 0.546 + tz * 0.454;
                if (arrow != null) {
                    boolean hit = false;
                    for (int i = 0; i < 8; i++) {
                        double u = i / 8.0;
                        // Player half width 0.3 plus the 0.3 margin projectiles get.
                        hit |= Math.abs(arrow[0] + arrow[2] * u - x - vx * u) < 0.6 && Math.abs(arrow[1] + arrow[3] * u - z - vz * u) < 0.6;
                    }
                    if (hit) hits++;
                    arrow[0] += arrow[2];
                    arrow[1] += arrow[3];
                    arrow[2] *= 0.99;
                    arrow[3] *= 0.99;
                    if (hit || Math.hypot(arrow[0], arrow[1]) > 60) arrow = null;
                }
                x += vx;
                z += vz;
            }
        }
        return 100.0 * hits / shots;
    }

    @Test void simulationBeatsRunningStraight() {
        double straight = hitRate(false, false), dodged = hitRate(true, false);
        double straightLead = hitRate(false, true), dodgedLead = hitRate(true, true);
        System.out.printf(Locale.ROOT, "Trefferquote ohne Vorhalten: geradeaus %.1f %%, ausweichen %.1f %%%n", straight, dodged);
        System.out.printf(Locale.ROOT, "Trefferquote mit Vorhalten:  geradeaus %.1f %%, ausweichen %.1f %%%n", straightLead, dodgedLead);
        assertTrue(dodged < straight / 3);
        assertTrue(dodgedLead < straightLead / 2);
    }

    @Test void getsOnTowardsTheCoverAcrossTheLineOfFire() {
        Dodge d = new Dodge(new Random(1));
        // The archer in the north, the cover in the south: with turns it comes south and never runs straight in the line.
        double x = 0, z = 0;
        for (int i = 0; i < 60; i++) {
            if (i % 10 == 0) d.turn();
            var s = d.next(x, z, 0.28, List.of(new Dodge.Shooter(0, -10)), List.of(), (a, b) -> true, (a, b) -> false, 0, 1);
            assertTrue(Math.abs(s.dx()) > 0.3);
            x += s.dx() * 0.28;
            z += s.dz() * 0.28;
        }
        assertTrue(z > 8, "z " + z);
    }
}

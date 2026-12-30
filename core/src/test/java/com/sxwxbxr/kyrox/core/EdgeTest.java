package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EdgeTest {
    @Test void stopsBeforeTheEdgeAndSlidesAlongIt() {
        // Ground ends at x = 0.12.
        double[] step = Edge.clip(0.28, 0.2, (x, z) -> x > 0.12);
        assertTrue(step[0] > 0 && step[0] <= 0.12);
        assertArrayEquals(new double[] {step[0], 0.2}, step);
    }

    @Test void freeOnSafeGroundAndStillWhereEverythingIsDeep() {
        assertArrayEquals(new double[] {0.3, -0.3}, Edge.clip(0.3, -0.3, (x, z) -> false));
        assertArrayEquals(new double[] {0, 0}, Edge.clip(0.3, -0.3, (x, z) -> true));
    }

    @Test void outsideCornerIsNotCutDiagonally() {
        // Only the two together leave the ground.
        double[] step = Edge.clip(0.2, 0.2, (x, z) -> x > 0.01 && z > 0.01);
        assertTrue(step[0] <= 0.01 || step[1] <= 0.01);
    }
}

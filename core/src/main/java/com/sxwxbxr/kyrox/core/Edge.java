package com.sxwxbxr.kyrox.core;

import java.util.function.BiPredicate;

/** Stops a step at an edge. */
public final class Edge {
    private static final double STEP = 0.05;

    private Edge() {}

    /**
     * Shortens a step until it no longer leads over a drop, in x, in z and then in both, as sneaking does.
     * @param deep whether standing this far from here would be a fall
     * @return x and z
     */
    public static double[] clip(double x, double z, BiPredicate<Double, Double> deep) {
        while (x != 0 && deep.test(x, 0.0)) x = less(x);
        while (z != 0 && deep.test(0.0, z)) z = less(z);
        while (x != 0 && z != 0 && deep.test(x, z)) {
            x = less(x);
            z = less(z);
        }
        return new double[] {x, z};
    }

    private static double less(double v) {
        return Math.abs(v) <= STEP ? 0 : v - Math.signum(v) * STEP;
    }
}

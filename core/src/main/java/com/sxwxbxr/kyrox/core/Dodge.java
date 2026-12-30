package com.sxwxbxr.kyrox.core;

import java.util.List;
import java.util.function.BiPredicate;
import java.util.random.RandomGenerator;

/** Picks a running direction that makes arrows miss. Skeletons aim at the current position, so crossing the line of fire is enough. */
public final class Dodge {
    public record Shooter(double x, double z) {}

    /** Horizontal position and velocity per tick. */
    public record Arrow(double x, double z, double vx, double vz) {}

    /** @param cover the direction ends out of sight of every shooter */
    public record Step(double dx, double dz, boolean cover) {}

    private static final int DIRECTIONS = 16;
    private static final int LOOKAHEAD = 10;
    private static final double HIT_RADIUS = 0.7;

    private final RandomGenerator random;
    private int side = 1;
    private int knownArrows;

    public Dodge(RandomGenerator random) {
        this.random = random;
        if (random.nextBoolean()) side = -1;
    }

    /**
     * @param walkable whether running from the current position to this absolute x/z is safe
     * @param covered whether no shooter sees this absolute x/z
     * @return null when every direction is blocked or gets hit: raise the shield or attack
     */
    public Step next(double x, double z, double speed, List<Shooter> shooters, List<Arrow> arrows,
                     BiPredicate<Double, Double> walkable, BiPredicate<Double, Double> covered) {
        return next(x, z, speed, shooters, arrows, walkable, covered, 0, 0);
    }

    /** The other side of the line of fire from now on. */
    public void turn() {
        side = -side;
    }

    /** @param gx,gz direction it should get on in, of length one, or zero */
    public Step next(double x, double z, double speed, List<Shooter> shooters, List<Arrow> arrows,
                     BiPredicate<Double, Double> walkable, BiPredicate<Double, Double> covered, double gx, double gz) {
        // Turning right after a shot also beats shooters that lead their target; not always, so that it stays unpredictable.
        if (arrows.size() > knownArrows && random.nextDouble() < 0.7) side = -side;
        knownArrows = arrows.size();

        Step best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < DIRECTIONS; i++) {
            double angle = 2 * Math.PI * i / DIRECTIONS;
            double dx = Math.cos(angle), dz = Math.sin(angle);
            double tx = x + dx * 2.5, tz = z + dz * 2.5;
            if (!walkable.test(tx, tz)) continue;
            if (hit(x, z, dx * speed, dz * speed, arrows)) continue;
            boolean cover = !shooters.isEmpty() && covered.test(tx, tz);
            double score = (cover ? 10 : 0) + 1.2 * (dx * gx + dz * gz);
            for (Shooter s : shooters) {
                double ax = x - s.x, az = z - s.z, d = Math.max(0.1, Math.hypot(ax, az));
                double away = (dx * ax + dz * az) / d;
                double across = (dx * -az + dz * ax) / d * side;
                score += (across + 0.45 * away) / shooters.size();
                // A second shooter in line with the run would hit like on a straight retreat.
                if (Math.abs(away) > 0.92) score -= 1;
            }
            if (score > bestScore) {
                bestScore = score;
                best = new Step(dx, dz, cover);
            }
        }
        return best;
    }

    static boolean hit(double x, double z, double vx, double vz, List<Arrow> arrows) {
        for (Arrow a : arrows) {
            double ax = a.x, az = a.z, avx = a.vx, avz = a.vz;
            for (int t = 1; t <= LOOKAHEAD; t++) {
                double px = x + vx * (t - 1), pz = z + vz * (t - 1);
                // Closest approach within the tick, in the frame of the runner.
                double rx = ax - px, rz = az - pz, rvx = avx - vx, rvz = avz - vz;
                double u = Damage.clamp(-(rx * rvx + rz * rvz) / Math.max(1e-9, rvx * rvx + rvz * rvz), 0, 1);
                if (Math.hypot(rx + rvx * u, rz + rvz * u) < HIT_RADIUS) return true;
                ax += avx;
                az += avz;
                avx *= 0.99;
                avz *= 0.99;
            }
        }
        return false;
    }
}

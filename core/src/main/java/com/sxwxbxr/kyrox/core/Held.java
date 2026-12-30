package com.sxwxbxr.kyrox.core;

/** Notices that running away gets nowhere, whatever the reason: stunned by a mod, webbed or squeezed in. Measured, so it needs no list of effects. */
public final class Held {
    /** Running covers more than two blocks in this many ticks. */
    private static final int TRY = 10;
    private static final double MOVED = 0.6;
    /** Long enough to win something before running is tried again. */
    private static final int REMEMBER = 40;
    /** Three seconds. */
    private static final int LATELY = 60;

    private final double[] lost = new double[LATELY];
    private double x, z;
    private int still, left, at;

    /** Once per tick. @param running the last tick asked for running @param loss health lost in this tick */
    public void tick(boolean running, double nowX, double nowZ, double loss) {
        lost[at++ % LATELY] = loss;
        if (left > 0) left--;
        if (!running || Math.hypot(nowX - x, nowZ - z) > MOVED) {
            x = nowX;
            z = nowZ;
            still = 0;
        } else if (++still >= TRY) {
            still = 0;
            left = REMEMBER;
        }
    }

    public boolean held() {
        return left > 0;
    }

    /** Health lost in the last three seconds, which is what the next three will cost. */
    public double lostLately() {
        return lostLately(LATELY);
    }

    /** The same for a shorter time, so that what happened before does not count. */
    public double lostLately(int ticks) {
        double sum = 0;
        for (int i = 1; i <= Math.min(ticks, LATELY); i++) sum += lost[Math.floorMod(at - i, LATELY)];
        return sum;
    }
}

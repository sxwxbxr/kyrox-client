package com.sxwxbxr.kyrox.core;

/** Armour that swallows damage from a charge or a shield, which recharges meanwhile. Everything in health points. */
public final class Power {
    private static final int WINDOW = 60, PAUSE = 40, FIGHT = 600;
    /** Changes per tick without the hits. */
    private final double[] steps = new double[WINDOW];
    private double left, full;
    private int at, filled, still = PAUSE + 1, sinceHit = 1000, sinceGood = FIGHT + 1;

    /** Once per tick. @param full 0 without such armour */
    public void tick(double left, double full, double reserve) {
        if (full <= 0 || Math.abs(full - this.full) > 0.01 * full) {
            // Other armour: nothing known about it yet.
            filled = at = 0;
            still = PAUSE + 1;
            sinceHit = 1000;
            sinceGood = FIGHT + 1;
        } else {
            double step = left - this.left;
            still = step > 0 ? 0 : still + 1;
            // What a hit takes is counted by the fight; only the slow use and the recharging belong here.
            boolean hit = step < -0.5;
            sinceHit = hit ? 0 : sinceHit + 1;
            steps[at] = hit ? 0 : step;
            at = (at + 1) % WINDOW;
            filled = Math.min(WINDOW, filled + 1);
        }
        this.left = Math.max(0, left);
        this.full = Math.max(0, full);
        sinceGood = full > 0 && left >= full * reserve ? 0 : sinceGood + 1;
    }

    /** Per tick; a source that has stopped counts for nothing at once. */
    public double rate() {
        double sum = 0;
        for (int i = 0; i < filled; i++) sum += steps[i];
        double rate = filled == 0 ? 0 : sum / filled;
        return still > PAUSE ? Math.min(0, rate) : rate;
    }

    public boolean rising() {
        return rate() > 0;
    }

    /** What it still swallows above the reserve within so many ticks. */
    public double extra(double reserve, int ticks) {
        return full <= 0 ? 0 : Math.max(0, Math.min(full, left + rate() * ticks) - reserve * full);
    }

    public boolean below(double share) {
        return full > 0 && left < share * full;
    }

    /** Was fine a moment ago: it runs out in this fight, and was not worn empty all along. */
    public boolean runningOut(double share) {
        return below(share) && sinceGood <= FIGHT;
    }

    /** Part of the last hit went in here, so the health lost says too little about the enemy. */
    public boolean swallowed(boolean pierces) {
        return sinceHit <= 5 || left > 0 && !pierces;
    }

    public int percent() {
        return full <= 0 ? 100 : (int) Math.round(100 * left / full);
    }
}

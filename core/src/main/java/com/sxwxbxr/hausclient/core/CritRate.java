package com.sxwxbxr.hausclient.core;

/** How many of the hits prepared as critical ones the server really counted as such. */
public final class CritRate {
    /** Ticks for the server's answer. */
    private static final int WAIT = 40;
    private int target, misses;
    private long since = -1;
    private double share;

    public void hit(int id, long now) {
        if (since >= 0) miss();
        target = id;
        since = now;
    }

    /** The server showed a critical hit on this entity. */
    public void seen(int id) {
        if (since < 0 || id != target) return;
        share += 0.25 * (1 - share);
        misses = 0;
        since = -1;
    }

    public void tick(long now) {
        if (since >= 0 && now - since > WAIT) miss();
    }

    private void miss() {
        share *= 0.75;
        misses++;
        since = -1;
    }

    /** 0 to 1, 0 until the first one is seen. */
    public double share() {
        return share;
    }

    /** Several in a row were plain hits: this server or weapon does not allow them. */
    public boolean refused() {
        return misses >= 3;
    }
}

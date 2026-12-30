package com.sxwxbxr.kyrox.core;

import java.util.HashMap;
import java.util.Map;

/** Foresees when each walker strikes, because a shield protects only some ticks after it was raised. */
public final class Parry {
    /** Ticks between two blows of nearly every walker. */
    private static final int INTERVAL = 20, FASTEST = 10;
    /** Who could strike but does not for this long is not waited for. */
    private static final int PATIENCE = 8;
    /** Blocks per tick of an enemy that was just pushed back or stands still, but may come at any time. */
    private static final double WALK = 0.12;
    public static final double NEVER = 99;

    private static final class Foe {
        long blow = -1000, seen, waiting = -1;
        int interval = INTERVAL;
        double distance, speed = WALK;
        boolean swinging;
    }

    private final Map<Integer, Foe> foes = new HashMap<>();

    /** Once per tick for each enemy near. @param swinging its arm moves */
    public void see(int id, long now, boolean swinging, double distance) {
        Foe f = foes.computeIfAbsent(id, i -> new Foe());
        if (f.seen == now - 1) f.speed = Math.max(WALK, 0.7 * f.speed + 0.3 * (f.distance - distance));
        if (swinging && !f.swinging) blow(id, now);
        f.swinging = swinging;
        f.distance = distance;
        f.seen = now;
    }

    /** It has struck: seen by its arm, or felt from those that have none. */
    public void blow(int id, long now) {
        Foe f = foes.computeIfAbsent(id, i -> new Foe());
        long since = now - f.blow;
        if (since < FASTEST / 2) return;
        f.interval = since < INTERVAL ? (int) Math.max(FASTEST, since) : INTERVAL;
        f.blow = now;
        f.waiting = -1;
    }

    /** Ticks until this enemy can strike, 0 for any moment now. @param reach distance from which it hits */
    public double next(int id, long now, double reach) {
        Foe f = foes.get(id);
        if (f == null || f.seen < now - 1) return NEVER;
        double next = Math.min(NEVER, Math.max(Math.max(0, f.distance - reach) / f.speed, f.blow + f.interval - now));
        if (next > 0) f.waiting = -1;
        return next;
    }

    /** This enemy is within reach and could strike, and has not stood there idly for too long. */
    public boolean waits(int id, long now) {
        Foe f = foes.get(id);
        if (f == null) return false;
        if (f.waiting < 0) f.waiting = now;
        return now - f.waiting < PATIENCE;
    }

    /** Forgets who is gone. */
    public void tick(long now) {
        foes.values().removeIf(f -> now - f.seen > 100 && now - f.blow > 100);
    }

    public void reset() {
        foes.clear();
    }
}

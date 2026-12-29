package com.sxwxbxr.hausclient.core;

import java.util.HashMap;
import java.util.Map;

/** Switches between the job (Baritone or the player) and fighting, and gives up on enemies that cannot be reached. */
public final class Guard {
    private static final int GIVE_UP_AFTER = 100;
    private static final int IGNORE_FOR = 400;
    private static final int CALM = 20;

    private final Map<Integer, Long> ignoredUntil = new HashMap<>();
    private boolean defending;
    private long lastThreat, lastProgress;
    private int target = -1;
    private double targetHealth;

    /** An enemy that has come into reach after all counts again at once, since it can hit too. */
    public boolean ignored(int id, long now, boolean inReach) {
        if (inReach) ignoredUntil.remove(id);
        return ignoredUntil.getOrDefault(id, 0L) > now;
    }

    /**
     * Call once per tick. @param id current enemy, -1 for none
     * @param health of that enemy; falling health or a hit in reach counts as progress
     * @return true while the job has to stay paused
     */
    public boolean tick(long now, int id, double health, boolean inReach) {
        if (id >= 0 && !ignored(id, now, inReach)) {
            if (!defending || id != target || health < targetHealth || inReach) lastProgress = now;
            target = id;
            targetHealth = health;
            lastThreat = now;
            defending = true;
            if (now - lastProgress >= GIVE_UP_AFTER) {
                ignoredUntil.put(id, now + IGNORE_FOR);
                defending = false;
            }
        } else if (defending && now - lastThreat >= CALM) {
            defending = false;
        }
        if (!defending) target = -1;
        return defending;
    }

    public void reset() {
        defending = false;
        target = -1;
        ignoredUntil.clear();
    }
}

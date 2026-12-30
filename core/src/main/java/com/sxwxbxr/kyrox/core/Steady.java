package com.sxwxbxr.kyrox.core;

import com.sxwxbxr.kyrox.core.Fight.Action;
import com.sxwxbxr.kyrox.core.Fight.Decision;
import com.sxwxbxr.kyrox.core.Fight.Enemy;
import java.util.List;

/** Keeps the fight from changing its mind every tick, and the head from jumping. */
public final class Steady {
    /** Ticks a decision lasts at least. */
    private static final int HOLD = 10;
    /** Ticks somebody who was cornered counts as cornered. */
    private static final int CORNERED = 15;

    private Decision last = Decision.NOTHING;
    private long since, corneredUntil;

    /** An emergency and the end of the last enemy count at once, everything else waits for its turn. @param weapons how many there are to choose from now */
    public Decision decide(long now, Decision next, List<Enemy> enemies, int weapons) {
        boolean urgent = next.action() == Action.BUNKER || next.action() == Action.BACK_OFF || enemies.isEmpty();
        boolean holds = last.action() == Action.FIGHT || last.action() == Action.SHOOT || last.action() == Action.RETREAT || last.action() == Action.HEAL;
        boolean valid = last.weapon() < weapons && (last.target() < 0 || enemies.stream().anyMatch(e -> e.id() == last.target() && (last.action() != Action.FIGHT || e.reachable())));
        if (next.action() != last.action()) {
            if (!urgent && holds && valid && now - since < HOLD) return last = new Decision(last.action(), last.target(), last.weapon(), next.outlook(), last.reason());
            since = now;
        }
        return last = next;
    }

    public boolean cornered(long now, boolean cornered) {
        if (cornered) corneredUntil = now + CORNERED;
        return now < corneredUntil;
    }

    /** The next angle on the way to the wanted one. */
    public static float turn(float from, float to, float most) {
        float way = (to - from) % 360;
        if (way > 180) way -= 360;
        if (way < -180) way += 360;
        return from + Math.max(-most, Math.min(most, way));
    }
}

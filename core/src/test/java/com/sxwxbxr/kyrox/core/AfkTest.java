package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import com.sxwxbxr.kyrox.core.Afk.*;
import org.junit.jupiter.api.Test;

class AfkTest {
    static State at(double health, double worstHit, boolean sheltered, boolean totem, boolean hadTotem) {
        return new State(health, 4, 0, worstHit, 0, sheltered, totem, hadTotem, false, 300, 20, 9, true, 9, 0, 0, 0);
    }

    static State job(int food, int meals, boolean tools, int free, int full, int idle, int restarts) {
        return new State(20, 4, 0, 0, 0, false, false, false, false, 300, food, meals, tools, free, full, idle, restarts);
    }

    static Action act(State s) { return Afk.decide(s, true).action(); }

    @Test void leavesBeforeTheDeadlyHit() {
        assertEquals(Action.GO_ON, act(at(9, 8, false, false, false)));
        assertEquals(Action.LEAVE, act(at(8, 8, false, false, false)));
        assertEquals(Action.GO_ON, act(at(8, 8, false, true, true)), "the totem takes that hit");
        assertEquals(Action.LEAVE, act(at(4, 0, false, true, true)));
        assertEquals(Action.GO_ON, act(at(2, 8, true, false, false)), "heals behind closed walls");
        assertEquals(Action.LEAVE, act(at(20, 0, true, false, true)), "last totem used");
    }

    @Test void leavesWhileDamageKeepsComing() {
        assertEquals(Action.LEAVE, act(new State(7, 4, 0, 6, 1, false, false, false, false, 300, 20, 9, true, 9, 0, 0, 0)), "poison makes the potion deadly");
        assertEquals(Action.GO_ON, act(new State(8, 4, 0, 6, 1, false, false, false, false, 300, 20, 9, true, 9, 0, 0, 0)));
        assertEquals(Action.LEAVE, act(new State(2, 4, 0, 0, 2, true, false, false, false, 300, 20, 9, true, 9, 0, 0, 0)), "wither kills behind walls too");
        assertEquals(Action.GO_ON, act(new State(2, 4, 0, 0, Damage.overTime(1, 0, false, 2, 20), true, false, false, false, 300, 20, 9, true, 9, 0, 0, 0)), "poison never takes the last point");
        assertEquals(3, Damage.overTime(2, 0, false, 20, 30));
        assertEquals(2, Damage.overTime(0, 2, true, 20, 20));
        assertEquals(43, Damage.explosion(3, 0), 1e-9);
        assertEquals(0, Damage.explosion(3, 6), 1e-9);
    }

    @Test void leavesInTheHalfOpenShelterOfTheFirstLongRun() {
        // 20:34:55: a witch (6) and a skeleton (1.92) in reach, poisoned, 7.18 health left. It counted no enemy then and stayed.
        assertEquals(Action.GO_ON, act(new State(7.18, 4, 0, 0, 0, false, false, false, false, 300, 20, 9, true, 9, 0, 0, 0)));
        assertEquals(Action.LEAVE, act(new State(7.18, 4, 0, 7.92, 1, false, false, false, false, 300, 20, 9, true, 9, 0, 0, 0)));
    }

    @Test void leavesLavaAndDeepWater() {
        assertEquals(Action.LEAVE, act(new State(20, 4, 0, 0, 0, false, true, true, true, 300, 20, 9, true, 9, 0, 0, 0)));
        assertEquals(Action.LEAVE, act(new State(20, 4, 0, 0, 0, false, true, true, false, 60, 20, 9, true, 9, 0, 0, 0)));
    }

    @Test void job() {
        assertEquals(Action.GO_ON, act(job(20, 0, true, 9, 0, 0, 0)));
        assertEquals(Action.END, act(job(6, 0, true, 9, 0, 0, 0)));
        assertEquals(Action.GO_ON, act(job(6, 1, true, 9, 0, 0, 0)));
        assertEquals(Action.END, act(job(20, 9, false, 9, 0, 0, 0)));
        assertEquals(Action.TRASH, act(job(20, 9, true, 2, 0, 0, 0)));
        assertEquals(Action.END, act(job(20, 9, true, 0, 200, 0, 0)));
        assertEquals(Action.RESTART, act(job(20, 9, true, 9, 0, 600, 4)));
        assertEquals(Action.END, act(job(20, 9, true, 9, 0, 600, 5)));
    }

    @Test void neverLeavesWhenSwitchedOff() {
        assertEquals(Action.GO_ON, Afk.decide(at(1, 8, false, false, true), false).action());
        assertEquals(Action.END, Afk.decide(job(20, 9, true, 9, 0, 600, 5), false).action());
    }

    @Test void namesEverythingMissing() {
        assertTrue(Afk.missing(new Kit(true, true, true, 8, 16, 3, false)).isEmpty());
        assertEquals(6, Afk.missing(new Kit(false, false, false, 7, 15, 2, false)).size());
    }

    @Test void leavesEarlyWhenItCannotGetAway() {
        // Fear Nightfall, 02:11:23: stunned, 12.06 health, 11.2 lost in three seconds. It stayed until 1 was left.
        assertEquals(Action.LEAVE, act(new State(12.06, 4, 11.2, 5.77, 0, false, false, false, false, 300, 20, 9, true, 9, 0, 0, 0)));
        assertEquals(Action.GO_ON, act(new State(19, 4, 3.1, 5.77, 0, false, false, false, false, 300, 20, 9, true, 9, 0, 0, 0)), "one hit is no reason");
        assertEquals(Action.GO_ON, act(new State(12.06, 4, 11.2, 5.77, 0, true, false, false, false, 300, 20, 9, true, 9, 0, 0, 0)), "behind closed walls");
    }
}

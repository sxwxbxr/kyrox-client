package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.sxwxbxr.kyrox.core.Fight.Action;
import com.sxwxbxr.kyrox.core.Fight.Decision;
import com.sxwxbxr.kyrox.core.Fight.Enemy;
import com.sxwxbxr.kyrox.core.Fight.Outlook;
import java.util.List;
import org.junit.jupiter.api.Test;

class SteadyTest {
    private static final List<Enemy> ONE = List.of(new Enemy(1, 20, new Damage.Defence(0, 0, 0, 0), 3, 20, 2, false, false, true, true));

    private static Decision d(Action a, int target) {
        return new Decision(a, target, -1, Outlook.CALM, "");
    }

    @Test void changesOfMindWait() {
        Steady s = new Steady();
        int changes = 0;
        Action was = null;
        for (int t = 0; t < 100; t++) {
            Action now = s.decide(t, d(t % 2 == 0 ? Action.FIGHT : Action.RETREAT, 1), ONE, 1).action();
            if (now != was) changes++;
            was = now;
        }
        assertEquals(true, changes <= 11, "changes " + changes);
    }

    @Test void emergenciesAndTheEndDoNotWait() {
        Steady s = new Steady();
        s.decide(0, d(Action.FIGHT, 1), ONE, 1);
        assertEquals(Action.BUNKER, s.decide(1, d(Action.BUNKER, -1), ONE, 1).action());
        s.decide(20, d(Action.FIGHT, 1), ONE, 1);
        assertEquals(Action.NONE, s.decide(21, Decision.NOTHING, List.of(), 1).action());
        s.decide(40, d(Action.FIGHT, 7), ONE, 1);
        assertEquals(Action.RETREAT, s.decide(41, d(Action.RETREAT, 1), ONE, 1).action(), "its target is gone");
    }

    @Test void turnsTheShortWay() {
        assertEquals(190, Steady.turn(170, -100, 20), 1e-3);
        assertEquals(-5, Steady.turn(0, 355, 20), 1e-3);
        assertEquals(700, Steady.turn(720, 340, 40), 1e-3);
    }
}

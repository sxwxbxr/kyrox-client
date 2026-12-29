package com.sxwxbxr.hausclient.core;

import static org.junit.jupiter.api.Assertions.*;

import com.sxwxbxr.hausclient.core.Damage.Defence;
import com.sxwxbxr.hausclient.core.Fight.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class FightTest {
    static final Weapon HAND = new Weapon(1, 5, false, false);
    static final Weapon SWORD = new Weapon(7, 12.5, true, false);
    static final Weapon AXE = new Weapon(9, 20, false, false);
    static final Weapon BOW = new Weapon(9, 22, false, true);

    static Enemy zombie(int id, double distance) {
        return new Enemy(id, 20, new Defence(2, 0, 0, 0), 3, 20, distance, false, false, true, true);
    }

    static Self self(double health, boolean canHeal, boolean cornered, boolean canBunker) {
        return new Self(health, 20, 6, canHeal, cornered, canBunker);
    }

    @Test void vanillaFormulas() {
        assertEquals(10, Damage.taken(10, Defence.NONE), 1e-9);
        // Full diamond: 20 armour, 8 toughness. 20 - 10/4 = 17.5 -> 30 % remain.
        assertEquals(3, Damage.taken(10, new Defence(20, 8, 0, 0)), 1e-9);
        assertEquals(0.6, Damage.taken(10, new Defence(20, 8, 20, 0)), 1e-9);
        assertEquals(8, Damage.taken(10, new Defence(0, 0, 0, 1)), 1e-9);
        assertEquals(0, Damage.taken(10, new Defence(0, 0, 0, 5)), 1e-9);
        assertEquals(2.5, Damage.scaled(3, 1), 1e-9);
        assertEquals(1, Damage.scaled(1, 1), 1e-9);
        assertEquals(4.5, Damage.scaled(3, 3), 1e-9);
    }

    @Test void weaponByKillTimeNotByDamage() {
        // 20 health: sword needs 3 hits in 37.5 ticks, the stronger axe 3 hits in 60.
        assertEquals(1, Fight.bestWeapon(List.of(AXE, SWORD), zombie(1, 2), false, 1));
        assertEquals(-1, Fight.bestWeapon(List.of(AXE, SWORD), zombie(1, 2), true, 1));
    }

    @Test void fightsOneZombieFleesFromTwelve() {
        var one = Fight.decide(self(20, false, false, false), List.of(zombie(1, 2)), List.of(HAND, SWORD), Action.NONE);
        assertEquals(Action.FIGHT, one.action());
        assertEquals(1, one.weapon());
        List<Enemy> many = new ArrayList<>();
        for (int i = 0; i < 12; i++) many.add(zombie(i, 3));
        assertEquals(Action.RETREAT, Fight.decide(self(20, false, false, false), many, List.of(HAND, SWORD), Action.NONE).action());
        assertEquals(Action.BUNKER, Fight.decide(self(20, false, true, true), many, List.of(HAND, SWORD), Action.NONE).action());
        assertEquals(Action.FIGHT, Fight.decide(self(20, false, true, false), many, List.of(HAND, SWORD), Action.NONE).action());
    }

    @Test void unknownEnemiesCountMore() {
        Enemy known = new Enemy(1, 40, Defence.NONE, 3.5, 20, 2, false, false, true, true);
        Enemy unknown = new Enemy(1, 40, Defence.NONE, 3.5, 20, 2, false, false, true, false);
        assertEquals(Action.FIGHT, Fight.decide(self(18, false, false, false), List.of(known), List.of(SWORD), Action.NONE).action());
        assertEquals(Action.RETREAT, Fight.decide(self(18, false, false, false), List.of(unknown), List.of(SWORD), Action.NONE).action());
    }

    @Test void lowHealth() {
        assertEquals(Action.HEAL, Fight.decide(self(5, true, false, false), List.of(zombie(1, 8)), List.of(SWORD), Action.FIGHT).action());
        assertEquals(Action.RETREAT, Fight.decide(self(5, false, false, false), List.of(zombie(1, 2)), List.of(SWORD), Action.FIGHT).action());
        // Healing needs room first.
        assertEquals(Action.RETREAT, Fight.decide(self(5, true, false, false), List.of(zombie(1, 2)), List.of(SWORD), Action.FIGHT).action());
    }

    @Test void hysteresisKeepsTheLastDecision() {
        Self s = self(8, false, false, false);
        assertEquals(Action.FIGHT, Fight.decide(s, List.of(zombie(1, 2)), List.of(SWORD), Action.FIGHT).action());
        assertEquals(Action.RETREAT, Fight.decide(s, List.of(zombie(1, 2)), List.of(SWORD), Action.RETREAT).action());
    }

    @Test void creeperBowAndUnreachable() {
        Enemy creeper = new Enemy(7, 20, Defence.NONE, 20, 30, 3, false, true, true, true);
        assertEquals(Action.BACK_OFF, Fight.decide(self(20, false, false, false), List.of(zombie(1, 1), creeper), List.of(SWORD), Action.FIGHT).action());
        assertEquals(Action.SHOOT, Fight.decide(self(20, false, false, false), List.of(zombie(1, 12)), List.of(SWORD, BOW), Action.NONE).action());
        Enemy away = new Enemy(2, 20, Defence.NONE, 2, 40, 12, true, false, false, true);
        assertEquals(Action.NONE, Fight.decide(self(20, false, false, false), List.of(away), List.of(SWORD), Action.NONE).action());
    }

    @Test void guardPausesResumesAndGivesUp() {
        Guard g = new Guard();
        assertFalse(g.tick(0, -1, 0, false));
        assertTrue(g.tick(1, 5, 20, false));
        assertTrue(g.tick(50, 5, 13, true));
        assertTrue(g.tick(60, -1, 0, false), "short calm keeps the pause");
        assertFalse(g.tick(80, -1, 0, false), "job goes on");
        assertTrue(g.tick(100, 6, 20, false));
        assertTrue(g.tick(199, 6, 20, false));
        assertFalse(g.tick(200, 6, 20, false), "no progress for five seconds");
        assertFalse(g.tick(300, 6, 20, false), "ignored");
        assertTrue(g.tick(301, 7, 20, false), "another enemy still counts");
        assertTrue(g.tick(600, 6, 20, false), "a second chance later");
    }
}

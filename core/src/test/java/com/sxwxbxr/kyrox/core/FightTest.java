package com.sxwxbxr.kyrox.core;

import static org.junit.jupiter.api.Assertions.*;

import com.sxwxbxr.kyrox.core.Damage.Defence;
import com.sxwxbxr.kyrox.core.Fight.*;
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
        return new Self(health, 20, 0.5, canHeal, cornered, canBunker, false, 0, false);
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

    /** Iron pickaxe and stone axe, reported from ATM11. */
    @Test void keepsTheChargedAxe() {
        Weapon pickaxe = new Weapon(4, 16.7, false, false), axe = new Weapon(9, 25, false, false);
        for (int health = 1; health <= 40; health++) {
            Enemy e = new Enemy(1, health, new Defence(2, 0, 0, 0), 3, 20, 2, false, false, true, true);
            for (double ready : new double[] {0, 0.5, 1}) assertEquals(0, Fight.bestWeapon(List.of(axe.held(ready), pickaxe), e, false, 1), health + " " + ready);
            // Only a last hit is worth it, every other time the axe comes out.
            assertEquals(health <= 3 ? 0 : 1, Fight.bestWeapon(List.of(pickaxe.held(1), axe), e, false, 1), "" + health);
            assertEquals(1, Fight.bestWeapon(List.of(pickaxe, axe), e, false, 1));
        }
        // Nearly the same: no change in either direction. Clearly better: change.
        Weapon iron = new Weapon(6, 12.5, true, false);
        assertEquals(0, Fight.bestWeapon(List.of(iron.held(1), SWORD), zombie(1, 2), false, 1));
        assertEquals(1, Fight.bestWeapon(List.of(HAND.held(1), SWORD), zombie(1, 2), false, 1));
        assertEquals(0, Fight.bestWeapon(List.of(pickaxe.held(1), HAND), zombie(1, 2), false, 1));
    }

    @Test void hidesFromAShooterOutOfReach() {
        Enemy witch = new Enemy(1, 26, Defence.NONE, 6, 40, 6, true, false, false, true);
        assertEquals(Action.NONE, Fight.decide(self(20, false, false, true), List.of(witch), List.of(SWORD), Decision.NOTHING).action());
        assertEquals(Action.BUNKER, Fight.decide(self(17, false, false, true), List.of(witch), List.of(SWORD), Decision.NOTHING).action());
        assertNotEquals(Action.BUNKER, Fight.decide(self(17, false, false, false), List.of(witch), List.of(SWORD), Decision.NOTHING).action());
    }

    @Test void fightsOneZombieFleesFromTwelve() {
        var one = Fight.decide(self(20, false, false, false), List.of(zombie(1, 2)), List.of(HAND, SWORD), Decision.NOTHING);
        assertEquals(Action.FIGHT, one.action());
        assertEquals(1, one.weapon());
        List<Enemy> many = new ArrayList<>();
        for (int i = 0; i < 12; i++) many.add(zombie(i, 3));
        assertEquals(Action.RETREAT, Fight.decide(self(20, false, false, false), many, List.of(HAND, SWORD), Decision.NOTHING).action());
        assertEquals(Action.BUNKER, Fight.decide(self(20, false, true, true), many, List.of(HAND, SWORD), Decision.NOTHING).action());
        assertEquals(Action.FIGHT, Fight.decide(self(20, false, true, false), many, List.of(HAND, SWORD), Decision.NOTHING).action());
    }

    static Decision after(Style style) {
        return new Decision(Action.NONE, -1, -1, new Outlook(0, 0, 1, 0, style, false), "");
    }

    static Outlook against(double health, double courage, Style before, Enemy... enemies) {
        return Fight.decide(new Self(health, 20, courage, false, false, false, false, 0, false), List.of(enemies), List.of(SWORD), after(before)).outlook();
    }

    /** 20 health, no armour: three sword hits in 37.5 ticks. */
    static Enemy dummy(double hit, double interval, boolean known) {
        return new Enemy(1, 20, Defence.NONE, hit, interval, 2, false, false, true, known);
    }

    @Test void countsHitsOfBothSides() {
        Outlook one = against(20, 0.5, null, dummy(3, 20, true));
        assertEquals(3, one.hitsToKill());
        assertEquals(7, one.hitsToDie());
        assertFalse(one.estimated());
        Outlook two = against(20, 0.5, null, dummy(3, 20, true), dummy(3, 20, false));
        assertEquals(6, two.hitsToKill());
        assertTrue(two.estimated());
        assertTrue(two.margin() < one.margin());
    }

    @Test void tempoOfTheEnemyCounts() {
        assertTrue(against(20, 0.5, null, dummy(3, 40, true)).margin() > 1.9 * against(20, 0.5, null, dummy(3, 20, true)).margin());
    }

    @Test void styleFollowsTheMargin() {
        // Expected loss is hit * 37.5 / 20 * 1.3, so the margin is 8.2 / hit.
        assertEquals(Style.BOLD, against(20, 0.5, null, dummy(3, 20, true)).style());
        assertEquals(Style.TIGHT, against(20, 0.5, null, dummy(6, 20, true)).style());
        assertEquals(Style.BAD, against(20, 0.5, null, dummy(10, 20, true)).style());
        double last = 1;
        for (double hit = 2; hit < 12; hit += 0.5) {
            double now = against(20, 0.5, null, dummy(hit, 20, true)).aggression();
            assertTrue(now <= last, "aggression never rises with a harder enemy");
            last = now;
        }
        assertEquals(0, last);
    }

    @Test void styleHoldsNearTheBorders() {
        // Margin 1.9 and 2.2 around the upper border, 0.95 and 1.1 around the lower one.
        assertEquals(Style.BOLD, against(20, 0.5, Style.BOLD, dummy(4.3, 20, true)).style());
        assertEquals(Style.TIGHT, against(20, 0.5, Style.TIGHT, dummy(3.7, 20, true)).style());
        assertEquals(Style.TIGHT, against(20, 0.5, Style.TIGHT, dummy(8.6, 20, true)).style());
        assertEquals(Style.BAD, against(20, 0.5, Style.BAD, dummy(7.4, 20, true)).style());
        assertEquals(Style.BOLD, against(20, 0.5, Style.BAD, dummy(1, 20, true)).style());
        // A health swing near the threshold does not flip either.
        assertEquals(Style.TIGHT, against(7, 0.5, Style.TIGHT, dummy(2.5, 20, true)).style());
        assertEquals(Style.BAD, against(7, 0.5, Style.BAD, dummy(1, 20, true)).style());
    }

    @Test void oneSliderMovesAllBorders() {
        assertEquals(Style.TIGHT, against(20, 0, null, dummy(3, 20, true)).style());
        assertEquals(Style.BOLD, against(20, 1, null, dummy(6, 20, true)).style());
        assertEquals(Style.BAD, against(8, 0, null, dummy(0.5, 20, true)).style());
        assertEquals(Style.BOLD, against(8, 1, null, dummy(0.5, 20, true)).style());
    }

    @Test void healsEarlierWhenTight() {
        Self s = new Self(12, 20, 0.5, true, false, false, false, 0, false);
        Enemy far = new Enemy(1, 20, Defence.NONE, 3.5, 20, 8, false, false, true, true);
        Enemy weak = new Enemy(1, 20, Defence.NONE, 1, 20, 8, false, false, true, true);
        assertEquals(Action.HEAL, Fight.decide(s, List.of(far), List.of(SWORD), Decision.NOTHING).action());
        assertEquals(Action.FIGHT, Fight.decide(s, List.of(weak), List.of(SWORD), Decision.NOTHING).action());
    }

    @Test void bunkerWhenAlmostDead() {
        assertEquals(Action.BUNKER, Fight.decide(self(3, true, false, true), List.of(zombie(1, 3)), List.of(SWORD), Decision.NOTHING).action());
        assertNotEquals(Action.BUNKER, Fight.decide(self(3, true, false, true), List.of(zombie(1, 9)), List.of(SWORD), Decision.NOTHING).action());
        assertNotEquals(Action.BUNKER, Fight.decide(self(3, true, false, false), List.of(zombie(1, 3)), List.of(SWORD), Decision.NOTHING).action());
    }

    @Test void returnsOnlyRecovered() {
        for (boolean recovers : new boolean[] {true, false}) {
            Self s = new Self(10, 20, 0.5, false, false, false, recovers, 0, false);
            assertEquals(recovers ? Style.BAD : Style.TIGHT, Fight.decide(s, List.of(zombie(1, 3)), List.of(SWORD), after(Style.BAD)).outlook().style() == Style.BAD ? Style.BAD : Style.TIGHT);
        }
        assertNotEquals(Style.BAD, Fight.decide(new Self(16, 20, 0.5, false, false, false, true, 0, false), List.of(zombie(1, 3)), List.of(SWORD), after(Style.BAD)).outlook().style());
    }

    @Test void fightsAGroupOneByOne() {
        var three = List.of(zombie(1, 5), zombie(2, 6), zombie(3, 4));
        Decision open = Fight.decide(self(20, false, false, false), three, List.of(SWORD), Decision.NOTHING);
        assertEquals(Action.FIGHT, open.action());
        assertEquals(Style.TIGHT, open.outlook().style());
        assertEquals(3, open.target(), "the nearest first");
        assertEquals(Style.BAD, Fight.decide(self(20, false, true, false), three, List.of(SWORD), Decision.NOTHING).outlook().style());
        assertTrue(against(20, 0.5, null, dummy(3, 20, true), dummy(0.1, 20, true)).margin() <= against(20, 0.5, null, dummy(3, 20, true)).margin());
    }

    @Test void retreatEnds() {
        var strong = List.of(dummy(12, 20, true));
        var shooter = List.of(new Enemy(1, 200, Defence.NONE, 6, 40, 5, true, false, true, true));
        for (int fled : new int[] {39, 40}) assertEquals(fled < 40 ? Action.RETREAT : Action.BUNKER,
                Fight.decide(new Self(20, 20, 0.5, false, false, true, false, fled, false), shooter, List.of(SWORD), Decision.NOTHING).action());
        for (int fled : new int[] {0, 199}) assertEquals(Action.RETREAT, Fight.decide(new Self(20, 20, 0.5, false, false, true, false, fled, false), strong, List.of(SWORD), Decision.NOTHING).action());
        assertEquals(Action.BUNKER, Fight.decide(new Self(20, 20, 0.5, false, false, true, false, 200, false), strong, List.of(SWORD), Decision.NOTHING).action());
        assertEquals(Action.FIGHT, Fight.decide(new Self(20, 20, 0.5, false, false, false, false, 200, false), strong, List.of(SWORD), Decision.NOTHING).action());
        assertEquals(Action.RETREAT, Fight.decide(new Self(8, 20, 0.5, false, false, false, false, 200, false), strong, List.of(SWORD), Decision.NOTHING).action(), "hopeless");
        assertEquals(Action.RETREAT, Fight.decide(new Self(5, 20, 0.5, false, false, false, false, 200, false), strong, List.of(SWORD), Decision.NOTHING).action());
    }

    @Test void unknownEnemiesCountMore() {
        assertEquals(Style.TIGHT, against(20, 0.5, null, dummy(7, 20, true)).style());
        assertEquals(Style.BAD, against(20, 0.5, null, dummy(7, 20, false)).style());
    }

    @Test void lowHealth() {
        assertEquals(Action.HEAL, Fight.decide(self(5, true, false, false), List.of(zombie(1, 8)), List.of(SWORD), after(Style.TIGHT)).action());
        assertEquals(Action.RETREAT, Fight.decide(self(5, false, false, false), List.of(zombie(1, 2)), List.of(SWORD), after(Style.TIGHT)).action());
        // At arm's length every bite costs more than it brings.
        assertEquals(Action.HEAL, Fight.decide(new Self(8, 20, 0.5, true, true, false, false, 0, false), List.of(zombie(1, 2.5), zombie(2, 2.5), zombie(3, 2.5)), List.of(SWORD), after(Style.BAD)).action());
        assertEquals(Action.FIGHT, Fight.decide(new Self(8, 20, 0.5, true, true, false, false, 0, false), List.of(zombie(1, 0.3), zombie(2, 0.5), zombie(3, 0.5)), List.of(SWORD), after(Style.BAD)).action());
        // Healing needs room first.
        assertEquals(Action.RETREAT, Fight.decide(self(5, true, false, false), List.of(zombie(1, 2)), List.of(SWORD), after(Style.TIGHT)).action());
    }

    @Test void creeperBowAndUnreachable() {
        Enemy creeper = new Enemy(7, 20, Defence.NONE, 20, 30, 3, false, true, true, true);
        assertEquals(Action.BACK_OFF, Fight.decide(self(20, false, false, false), List.of(zombie(1, 1), creeper), List.of(SWORD), after(Style.TIGHT)).action());
        assertEquals(Action.SHOOT, Fight.decide(self(20, false, false, false), List.of(zombie(1, 12)), List.of(SWORD, BOW), Decision.NOTHING).action());
        Enemy away = new Enemy(2, 20, Defence.NONE, 2, 40, 12, true, false, false, true);
        assertEquals(Action.NONE, Fight.decide(self(20, false, false, false), List.of(away), List.of(SWORD), Decision.NOTHING).action());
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
        Guard late = new Guard();
        late.tick(0, 6, 20, false);
        assertFalse(late.tick(100, 6, 20, false), "given up");
        assertTrue(late.ignored(6, 150, false));
        assertFalse(late.ignored(6, 150, true), "it stands beside the player and hits");
        assertTrue(late.tick(150, 6, 20, true), "so it is fought at once");
    }

    @Test void hitsBackOrBuildsWhenRunningGetsNowhere() {
        Self held = new Self(12, 20, 0.5, true, false, true, true, 15, true), free = new Self(12, 20, 0.5, true, false, true, true, 15, false);
        var strong = new Enemy(1, 200, Defence.NONE, 4, 20, 1.2, false, false, true, true);
        var further = new Enemy(1, 200, Defence.NONE, 4, 20, 2.5, false, false, true, true);
        assertEquals(Action.RETREAT, Fight.decide(free, List.of(strong), List.of(SWORD), Decision.NOTHING).action());
        assertEquals(Action.FIGHT, Fight.decide(held, List.of(strong), List.of(SWORD), Decision.NOTHING).action(), "in the way of the walls");
        assertEquals(Action.BUNKER, Fight.decide(held, List.of(further), List.of(SWORD), Decision.NOTHING).action());
        assertEquals(Action.FIGHT, Fight.decide(new Self(12, 20, 0.5, false, false, false, true, 15, true), List.of(further), List.of(SWORD), Decision.NOTHING).action(), "no blocks");
    }

    private static Enemy witch(double distance, boolean reachable) {
        return new Enemy(9, 26, Defence.NONE, 6, 60, distance, true, false, reachable, true, true);
    }

    private static Fight.Self healthy(double health) {
        return new Fight.Self(health, 20, 0.5, false, false, true, true, 0, false);
    }

    @Test void theWitchComesBeforeTheZombie() {
        Enemy zombie = new Enemy(1, 20, Defence.NONE, 3, 20, 2, false, false, true, true);
        var sword = List.of(new Weapon(7, 12.5, true, false));
        assertEquals(9, Fight.decide(healthy(20), List.of(zombie, witch(7, true)), sword, Decision.NOTHING).target());
        assertEquals(1, Fight.decide(healthy(20), List.of(zombie, witch(7, false)), sword, Decision.NOTHING).target());
    }

    @Test void nobodyRunsAtAWitchWithLittleHealthButStaysWithHer() {
        var sword = List.of(new Weapon(7, 12.5, true, false));
        Decision far = Fight.decide(healthy(8), List.of(witch(7, true)), sword, Decision.NOTHING);
        assertNotEquals("Witch first", far.reason());
        Decision near = new Decision(Fight.Action.FIGHT, 9, 0, Fight.Outlook.CALM, "");
        assertEquals("Witch first", Fight.decide(healthy(8), List.of(witch(2, true)), sword, near).reason());
    }

    @Test void weakenedItLeavesTheWitchAlone() {
        Decision near = new Decision(Fight.Action.FIGHT, 9, 0, Fight.Outlook.CALM, "");
        Decision d = Fight.decide(healthy(12), List.of(witch(2, true)), List.of(new Weapon(2, 12.5, true, false)), near);
        assertEquals(Fight.Action.BUNKER, d.action());
    }
}

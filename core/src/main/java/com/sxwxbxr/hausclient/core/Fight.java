package com.sxwxbxr.hausclient.core;

import com.sxwxbxr.hausclient.core.Damage.Defence;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Weighs a fight and says what to do next. Pure function of what the client can see. */
public final class Fight {
    public enum Action { NONE, FIGHT, SHOOT, BACK_OFF, HEAL, RETREAT, BUNKER }

    /** @param damage per full hit before armour @param cooldown ticks between full hits */
    public record Weapon(double damage, double cooldown, boolean sweep, boolean ranged) {}

    /** @param hit expected loss per hit after own armour @param interval ticks between its hits @param known false = guessed */
    public record Enemy(int id, double health, Defence defence, double hit, double interval, double distance,
                        boolean ranged, boolean exploding, boolean reachable, boolean known) {}

    /** @param health including absorption @param retreatBelow health at which fighting stops */
    public record Self(double health, double maxHealth, double retreatBelow, boolean canHeal, boolean cornered, boolean canBunker) {}

    public record Decision(Action action, int target, int weapon, String reason) {}

    private static final double RESERVE = 1.3;
    private static final double UNKNOWN = 1.5;
    private static final double MELEE_FROM = 6;

    private Fight() {}

    /** Ticks until this weapon kills the enemy. */
    public static double ticksToKill(Weapon w, Enemy e) {
        double hit = Damage.taken(w.damage, e.defence);
        return hit <= 0 ? 1e6 : Math.ceil(e.health / hit) * Math.max(10, w.cooldown);
    }

    public static int bestWeapon(List<Weapon> weapons, Enemy e, boolean ranged, int group) {
        int best = -1;
        double bestTicks = Double.MAX_VALUE;
        for (int i = 0; i < weapons.size(); i++) {
            Weapon w = weapons.get(i);
            if (w.ranged != ranged) continue;
            double ticks = ticksToKill(w, e) * (w.sweep && group > 1 ? 0.8 : 1);
            if (ticks < bestTicks) {
                bestTicks = ticks;
                best = i;
            }
        }
        return best;
    }

    private static double perTick(Enemy e) {
        return e.hit * (e.known ? 1 : UNKNOWN) / Math.max(10, e.interval);
    }

    /** Loss until all are dead, killing the most dangerous per kill time first. */
    public static double expectedLoss(List<Enemy> order, List<Weapon> weapons) {
        double time = 0, loss = 0;
        for (Enemy e : order) {
            time += ticksToKill(weapons.get(bestWeapon(weapons, e, false, order.size())), e);
            loss += time * perTick(e);
        }
        return loss;
    }

    /** @param weapons must contain at least one melee weapon (the bare hand) */
    public static Decision decide(Self self, List<Enemy> enemies, List<Weapon> weapons, Action previous) {
        if (enemies.isEmpty()) return new Decision(Action.NONE, -1, -1, "Kein Gegner");

        for (Enemy e : enemies)
            if (e.exploding && e.distance < 5) return new Decision(Action.BACK_OFF, e.id, -1, "Creeper zündet");

        List<Enemy> order = new ArrayList<>(enemies);
        order.sort(Comparator.comparingDouble((Enemy e) -> -perTick(e) / ticksToKill(weapons.get(bestWeapon(weapons, e, false, 1)), e))
                .thenComparingDouble(Enemy::distance));
        double loss = expectedLoss(order, weapons) * RESERVE;
        boolean fleeing = previous == Action.RETREAT || previous == Action.BUNKER || previous == Action.HEAL;
        // Hysteresis: leaving a fight needs a clearly bad outlook, returning to it a clearly good one.
        boolean losing = loss * (fleeing ? 1.25 : 0.8) >= self.health;
        double threshold = self.retreatBelow * (fleeing ? 1.4 : 1);

        if (self.health <= threshold || losing) {
            String why = self.health <= threshold ? "Leben unter Schwelle" : "Kampf zu teuer: " + Math.round(loss) + " von " + Math.round(self.health);
            double nearest = enemies.stream().mapToDouble(Enemy::distance).min().orElse(99);
            if (self.cornered && self.canBunker) return new Decision(Action.BUNKER, -1, -1, why + ", eingekesselt");
            if (self.canHeal && self.health < self.maxHealth * 0.8 && (nearest > 4 || self.cornered))
                return new Decision(Action.HEAL, -1, -1, why + ", heile");
            if (!self.cornered) return new Decision(Action.RETREAT, order.get(0).id, -1, why);
            // Cornered without blocks or healing: hitting back beats standing at the wall.
        }

        for (Enemy e : order) {
            int bow = bestWeapon(weapons, e, true, 1);
            if (bow >= 0 && e.distance > MELEE_FROM) return new Decision(Action.SHOOT, e.id, bow, "Fernkampf auf Distanz");
            if (!e.reachable) continue;
            int w = bestWeapon(weapons, e, false, enemies.size());
            return new Decision(Action.FIGHT, e.id, w, "Verlust " + Math.round(loss) + " von " + Math.round(self.health));
        }
        return new Decision(Action.NONE, -1, -1, "Nicht erreichbar");
    }
}

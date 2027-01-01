package com.sxwxbxr.kyrox.core;

import com.sxwxbxr.kyrox.core.Damage.Defence;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Weighs a fight and says what to do next. Pure function of what the client can see. */
public final class Fight {
    public enum Action { NONE, FIGHT, SHOOT, BACK_OFF, HEAL, RETREAT, BUNKER }

    /** @param damage per full hit before armour @param cooldown ticks between full hits @param ready 0 to 1 charge of the one in the hand, -1 for the others */
    public record Weapon(double damage, double cooldown, boolean sweep, boolean ranged, double ready) {
        public Weapon(double damage, double cooldown, boolean sweep, boolean ranged) {
            this(damage, cooldown, sweep, ranged, -1);
        }

        public Weapon held(double ready) {
            return new Weapon(damage, cooldown, sweep, ranged, ready);
        }
    }

    /** @param hit expected loss per hit after own armour @param interval ticks between its hits @param known false = guessed
     * @param first throws potions: only close to it is it harmless, because it drinks after a hit */
    public record Enemy(int id, double health, Defence defence, double hit, double interval, double distance,
                        boolean ranged, boolean exploding, boolean reachable, boolean known, boolean first) {
        public Enemy(int id, double health, Defence defence, double hit, double interval, double distance, boolean ranged, boolean exploding, boolean reachable, boolean known) {
            this(id, health, defence, hit, interval, distance, ranged, exploding, reachable, known, false);
        }
    }

    /** How the fight looks: plenty of reserve, close, or lost. */
    public enum Style {
        BOLD("Attack"), TIGHT("Careful"), BAD("Retreat");

        public final String label;

        Style(String label) {
            this.label = label;
        }
    }

    /** @param health including absorption @param courage 0 careful to 1 brave, the one slider of the menu @param recovers health comes back by itself or by an item
     * @param fled ticks spent running from these enemies @param held running gets nowhere */
    public record Self(double health, double maxHealth, double courage, boolean canHeal, boolean cornered, boolean canBunker, boolean recovers, int fled, boolean held) {
        /** Below this health the fight counts as lost, whatever the numbers say. */
        double lowHealth() {
            return maxHealth * (0.45 - 0.3 * courage);
        }

        /** Health at which a lost fight is taken up again; two hits above the limit would only repeat it. */
        double returnHealth() {
            return recovers ? Math.max(lowHealth() * 1.4, maxHealth * 0.75) : lowHealth() * 1.4;
        }
    }

    /**
     * The two numbers that steer the fight. @param hitsToKill all enemies together @param hitsToDie from their average hit
     * @param margin health divided by the expected loss, which is hitsToDie / hitsToKill with the tempo of both sides
     * @param aggression 0 to 1, follows the margin without steps @param estimated an enemy value is guessed
     */
    public record Outlook(int hitsToKill, int hitsToDie, double margin, double aggression, Style style, boolean estimated) {
        public static final Outlook CALM = new Outlook(0, 0, 99, 1, null, false);
    }

    public record Decision(Action action, int target, int weapon, Outlook outlook, String reason) {
        public static final Decision NOTHING = new Decision(Action.NONE, -1, -1, Outlook.CALM, "No enemy");
    }

    private static final double RESERVE = 1.3;
    private static final double CLEARLY_BETTER = 1.25;
    private static final double TIGHT_FROM = 1, BOLD_FROM = 2;
    /** A style is left only when its border is crossed by this much. */
    private static final double HYSTERESIS = 1.2;
    private static final double UNKNOWN = 1.5;
    private static final double MELEE_FROM = 6;
    /** Running longer than this neither wins nor heals enough. */
    private static final int FLEE_LIMIT = 200;
    /** Arrows and potions keep hitting whoever runs from them. */
    private static final int FLEE_FROM_SHOOTERS = 40;
    /** Who stands this close is in the way of the walls. */
    private static final double IN_THE_WAY = 1.5;
    /** Below this margin running on is still better than turning around. */
    private static final double HOPELESS = 0.5;
    /** Hits a group still lands when it is met one by one, because every blow pushes the first one back. */
    private static final double SINGLED = 0.6;

    /** Below this share of the health a shooter out of reach has done enough. */
    private static final double HURT = 0.9;

    private Fight() {}

    /** Ticks until this weapon kills the enemy. */
    public static double ticksToKill(Weapon w, Enemy e) {
        double hit = Damage.taken(w.damage, e.defence);
        return hit <= 0 ? 1e6 : Math.ceil(e.health / hit) * Math.max(10, w.cooldown);
    }

    /** The held weapon may have its charge already, every other one starts from nothing. */
    private static double ticksFromNow(Weapon w, Enemy e) {
        return ticksToKill(w, e) - (w.ready < 0 ? 0 : w.cooldown * w.ready);
    }

    /** Hits weaker and does clearly less over time than another one, like a pickaxe beside an axe. */
    private static boolean outclassed(Weapon w, List<Weapon> weapons) {
        return weapons.stream().anyMatch(o -> o.ranged == w.ranged && o.damage > w.damage && o.damage / Math.max(10, o.cooldown) > CLEARLY_BETTER * w.damage / Math.max(10, w.cooldown));
    }

    /** The one that ends the fight first. The held one stays until another is clearly better, because changing loses the charge. */
    public static int bestWeapon(List<Weapon> weapons, Enemy e, boolean ranged, int group) {
        int best = -1, held = -1;
        double bestTicks = Double.MAX_VALUE, heldTicks = 0;
        for (int i = 0; i < weapons.size(); i++) {
            Weapon w = weapons.get(i);
            if (w.ranged != ranged) continue;
            boolean finishes = w.ready >= 1 && Damage.taken(w.damage, e.defence) >= e.health;
            if (outclassed(w, weapons) && !finishes) continue;
            double ticks = ticksFromNow(w, e) * (w.sweep && group > 1 ? 0.8 : 1);
            if (w.ready >= 0) {
                held = i;
                heldTicks = ticks;
            }
            if (ticks < bestTicks) {
                bestTicks = ticks;
                best = i;
            }
        }
        return held >= 0 && heldTicks <= bestTicks * CLEARLY_BETTER ? held : best;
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

    /** Loss when stepping back keeps the walkers in a row, so only the first of them hits. Shooters always do. */
    static double singledLoss(List<Enemy> order, List<Weapon> weapons) {
        double time = 0, loss = 0, worst = 0;
        for (Enemy e : order) {
            double kill = ticksToKill(weapons.get(bestWeapon(weapons, e, false, 1)), e);
            time += kill;
            worst = Math.max(worst, kill * perTick(e));
            loss += e.ranged ? time * perTick(e) : kill * perTick(e) * SINGLED;
        }
        return Math.max(loss, worst);
    }

    static Outlook outlook(Self self, List<Enemy> order, List<Weapon> weapons, Style previous) {
        int kill = 0;
        double loss = (self.cornered ? expectedLoss(order, weapons) : singledLoss(order, weapons)) * RESERVE, perTick = 0, hitsPerTick = 0;
        boolean estimated = false;
        for (Enemy e : order) {
            double hit = Damage.taken(weapons.get(bestWeapon(weapons, e, false, order.size())).damage, e.defence);
            kill += hit <= 0 ? 999 : (int) Math.ceil(e.health / hit);
            perTick += perTick(e);
            hitsPerTick += 1 / Math.max(10, e.interval);
            estimated |= !e.known;
        }
        int die = perTick <= 0 ? 999 : (int) Math.min(999, Math.ceil(self.health / (perTick / hitsPerTick)));
        double margin = loss <= 0 ? 99 : Math.min(99, self.health / loss);
        double seen = margin * Math.pow(2, 2 * self.courage - 1);
        double aggression = Damage.clamp((seen - 0.5) / 2.5, 0, 1);

        double bold = BOLD_FROM * (previous == Style.BOLD ? 1 / HYSTERESIS : previous == null ? 1 : HYSTERESIS);
        double tight = TIGHT_FROM * (previous == Style.BAD ? HYSTERESIS : previous == null ? 1 : 1 / HYSTERESIS);
        Style style = seen >= bold ? Style.BOLD : seen >= tight ? Style.TIGHT : Style.BAD;
        if (self.health <= (previous == Style.BAD ? self.returnHealth() : self.lowHealth())) style = Style.BAD;
        return new Outlook(kill, die, margin, style == Style.BAD ? 0 : aggression, style, estimated);
    }

    /** @param weapons must contain at least one melee weapon (the bare hand) */
    public static Decision decide(Self self, List<Enemy> enemies, List<Weapon> weapons, Decision previous) {
        if (enemies.isEmpty()) return Decision.NOTHING;

        List<Enemy> order = new ArrayList<>(enemies);
        order.sort(Comparator.comparingDouble((Enemy e) -> -perTick(e) / ticksToKill(weapons.get(bestWeapon(weapons, e, false, 1)), e))
                .thenComparingDouble(Enemy::distance));
        Outlook o = outlook(self, order, weapons, previous.outlook.style);
        double nearest = enemies.stream().mapToDouble(Enemy::distance).min().orElse(99);

        for (Enemy e : enemies)
            if (e.exploding && e.distance < 5) return new Decision(Action.BACK_OFF, e.id, -1, o, "Creeper is about to explode");

        boolean canBunker = self.canBunker && !(self.held && nearest <= IN_THE_WAY);
        if (canBunker && nearest <= MELEE_FROM && self.health <= self.lowHealth())
            return new Decision(Action.BUNKER, -1, -1, o, "Health very low, building a shelter");
        Enemy witch = enemies.stream().filter(e -> e.first && e.reachable).min(Comparator.comparingDouble((Enemy e) -> e.id == previous.target ? 0 : e.distance)).orElse(null);
        if (witch != null) {
            boolean engaged = previous.action == Action.FIGHT && previous.target == witch.id;
            // Weakened by one of her potions it may take longer than the health lasts.
            boolean worth = o.style != Style.BAD || enemies.size() == 1 && o.margin >= 1;
            if (worth && self.health > Math.max(self.lowHealth() + (engaged ? 0 : witch.hit / 2), witch.hit * (engaged ? 1.3 : 1.6)))
                return new Decision(Action.FIGHT, witch.id, bestWeapon(weapons, witch, false, 1), o, "Witch first");
            // Too little for the way to her, and running from her step by step only brings more potions.
            if (canBunker && self.health < self.maxHealth * HURT) return new Decision(Action.BUNKER, -1, -1, o, "Health too low for the witch");
        }
        if (o.style == Style.BAD) {
            String why = self.health <= self.returnHealth() ? "Health low" : "Fight too costly";
            if ((self.cornered || self.held) && canBunker) return new Decision(Action.BUNKER, -1, -1, o, why + (self.held ? ", cannot get away" : ", surrounded"));
            boolean enough = self.fled >= FLEE_LIMIT;
            boolean shot = self.fled >= FLEE_FROM_SHOOTERS && order.stream().anyMatch(Enemy::ranged);
            if ((enough || shot) && canBunker) return new Decision(Action.BUNKER, -1, -1, o, "Retreat takes too long, building a shelter");
            if (self.canHeal && self.health < self.maxHealth * 0.8 && (nearest > 4 || self.cornered && nearest > IN_THE_WAY))
                return new Decision(Action.HEAL, -1, -1, o, why + ", healing");
            if (!self.cornered && !self.held && !(enough && self.health > self.lowHealth() && o.margin >= HOPELESS)) return new Decision(Action.RETREAT, order.get(0).id, -1, o, why);
            // Cornered without blocks or healing, or running for nothing: hitting back is better.
        }
        if (o.style == Style.TIGHT && self.canHeal && nearest > 4 && self.health < self.maxHealth * (0.8 - 0.3 * self.courage))
            return new Decision(Action.HEAL, -1, -1, o, "Close, healing early");

        for (Enemy e : order) {
            int bow = bestWeapon(weapons, e, true, 1);
            if (bow >= 0 && e.distance > MELEE_FROM) return new Decision(Action.SHOOT, e.id, bow, o, "Shooting from a distance");
            if (!e.reachable) continue;
            // Walking past the first one to a weaker one behind it would bring both into reach.
            if (o.style != Style.BOLD) e = enemies.stream().filter(Enemy::reachable).min(Comparator.comparingDouble(Enemy::distance)).orElse(e);
            // The same one until it is dead, or the look would swing between two that are as near.
            if (previous.action == Action.FIGHT) for (Enemy old : enemies) if (old.id == previous.target && old.reachable && old.distance <= Math.max(3, e.distance + 1)) e = old;
            return new Decision(Action.FIGHT, e.id, bestWeapon(weapons, e, false, enemies.size()), o,
                    o.style == Style.BAD && self.held ? "Cannot get away, hitting back" : o.style == Style.BOLD ? "Enough in reserve" : "Close, hit and step back");
        }
        // A witch on a ledge would go on throwing for ever.
        if (canBunker && self.health < self.maxHealth * HURT && order.stream().anyMatch(Enemy::ranged))
            return new Decision(Action.BUNKER, -1, -1, o, "Archer out of reach, building a shelter");
        return new Decision(Action.NONE, -1, -1, o, "Out of reach");
    }
}

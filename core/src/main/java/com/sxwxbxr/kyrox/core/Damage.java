package com.sxwxbxr.kyrox.core;

/** Vanilla damage formulas (CombatRules, LivingEntity, Player of 26.1.2). */
public final class Damage {
    private Damage() {}

    public record Defence(double armor, double toughness, double protection, int resistance) {
        public static final Defence NONE = new Defence(0, 0, 0, 0);
    }

    /** @param resistance effect level, 0 = no effect */
    public static double taken(double raw, Defence d) {
        double real = clamp(d.armor - raw / (2 + d.toughness / 4), d.armor * 0.2, 20);
        double damage = raw * (1 - real / 25);
        damage *= Math.max(0, 25 - d.resistance * 5) / 25.0;
        return damage * (1 - clamp(d.protection, 0, 20) / 25);
    }

    /** What was dealt when so much got through this armour, the other way round than {@link #taken}. */
    public static double raw(double taken, Defence d) {
        double low = 0, high = 1000;
        // Nothing gets through or more than anything deals: then the loss itself is all that is known.
        if (taken(high, d) <= taken) return taken;
        for (int i = 0; i < 50; i++) {
            double mid = (low + high) / 2;
            if (taken(mid, d) < taken) low = mid; else high = mid;
        }
        return high;
    }

    /** Damage of mobs against players. @param difficulty 0 peaceful, 1 easy, 2 normal, 3 hard */
    public static double scaled(double raw, int difficulty) {
        return switch (difficulty) {
            case 0 -> 0;
            case 1 -> Math.min(raw / 2 + 1, raw);
            case 3 -> raw * 1.5;
            default -> raw;
        };
    }

    /** Before armour, for a target in full view. @param distance between the feet of both */
    public static double explosion(double power, double distance) {
        double near = 1 - distance / (2 * power);
        return near <= 0 ? 0 : (near * near + near) / 2 * 7 * 2 * power + 1;
    }

    /** Largest loss by effects within so many ticks. @param poison level from 1, 0 for none; it stops at one health point @param wither the same */
    public static double overTime(int poison, int wither, boolean fire, double health, int ticks) {
        double p = poison <= 0 ? 0 : Math.ceil(ticks / (double) Math.max(1, 25 >> (poison - 1)));
        double w = wither <= 0 ? 0 : Math.ceil(ticks / (double) Math.max(1, 40 >> (wither - 1)));
        return Math.min(p, Math.max(0, health - 1)) + w + (fire ? Math.ceil(ticks / 20.0) : 0);
    }

    static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }

    private static final java.util.Set<String> SURROUNDINGS = new java.util.HashSet<>(java.util.Arrays.asList("fall", "drown", "lava", "inFire", "onFire", "hotFloor", "campfire",
            "starve", "inWall", "cramming", "cactus", "flyIntoWall", "freeze", "sweetBerryBush", "stalagmite", "fallingBlock", "fallingStalactite", "outOfWorld", "outsideBorder", "genericKill"));

    /** Damage that nobody throws or strikes, against which walls do not help. @param id as in the death messages */
    public static boolean surroundings(String id) {
        return SURROUNDINGS.contains(id);
    }
}

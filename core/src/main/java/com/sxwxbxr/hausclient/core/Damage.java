package com.sxwxbxr.hausclient.core;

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

    /** Damage of mobs against players. @param difficulty 0 peaceful, 1 easy, 2 normal, 3 hard */
    public static double scaled(double raw, int difficulty) {
        return switch (difficulty) {
            case 0 -> 0;
            case 1 -> Math.min(raw / 2 + 1, raw);
            case 3 -> raw * 1.5;
            default -> raw;
        };
    }

    static double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}

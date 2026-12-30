package com.sxwxbxr.kyrox.core;

import java.util.Properties;

/** Remembers per entity type how hard it really hit, apart from the armour worn at the time, so that it stays right with other armour. */
public final class DamageMemory {
    public final Properties values = new Properties();

    /** @param pierces armour did not count, as with magic */
    public void learn(String type, double lost, Damage.Defence worn, boolean pierces) {
        String key = pierces ? "magie." + type : "roh." + type;
        double hit = pierces ? lost : Damage.raw(lost, worn), old = value(key);
        // Jumps up at once, comes down slowly: underestimating an enemy is the expensive mistake.
        values.setProperty(key, String.valueOf(old < 0 || hit > old ? hit : old * 0.9 + hit * 0.1));
    }

    /** @return expected loss per hit with this armour, or -1 when this type never hit */
    public double get(String type, Damage.Defence worn) {
        double raw = value("roh." + type);
        return Math.max(value("magie." + type), raw < 0 ? -1 : Damage.taken(raw, worn));
    }

    private double value(String key) {
        try {
            return Double.parseDouble(values.getProperty(key, "-1"));
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}

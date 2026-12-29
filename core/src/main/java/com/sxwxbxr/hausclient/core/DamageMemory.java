package com.sxwxbxr.hausclient.core;

import java.util.Properties;

/** Remembers per entity type how hard it really hit, already reduced by the armour worn at the time. */
public final class DamageMemory {
    public final Properties values = new Properties();

    public void learn(String type, double lost) {
        double old = get(type);
        // Jumps up at once, comes down slowly: underestimating an enemy is the expensive mistake.
        values.setProperty(type, String.valueOf(old < 0 || lost > old ? lost : old * 0.9 + lost * 0.1));
    }

    /** @return expected loss per hit, or -1 when this type never hit */
    public double get(String type) {
        try {
            return Double.parseDouble(values.getProperty(type, "-1"));
        } catch (NumberFormatException e) {
            return -1;
        }
    }
}

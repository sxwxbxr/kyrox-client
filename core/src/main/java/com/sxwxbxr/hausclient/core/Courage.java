package com.sxwxbxr.hausclient.core;

/**
 * Finds the value between careful (0) and brave (1). Armour and weapon already are in the numbers of {@link Fight},
 * so only what those leave out counts here: what saves a lost fight, and how much really was lost lately.
 */
public final class Courage {
    /** @param heals healing items @param bunker enough blocks for the shelter */
    public record Kit(boolean totem, int heals, boolean shield, boolean bunker) {
        double value() {
            return 0.3 + (totem ? 0.15 : 0) + 0.05 * Math.min(3, heals) + (shield ? 0.05 : 0) + (bunker ? 0.1 : 0);
        }
    }

    /** Unattended mining never gets braver than this. */
    public static final double UNATTENDED = 0.5;
    private static final double FORGET = 1 / 100.0, RECOVER = 0.001;

    private double lately, value = 1;

    /** Once per tick. @param lost health lost in this tick @return drops at once, rises by 0.02 a second */
    public double tick(Kit kit, double lost, double maxHealth, double limit) {
        lately = lately * (1 - FORGET) + Math.max(0, lost);
        double wanted = Damage.clamp(Math.min(limit, kit.value()) - lately / maxHealth, 0, 1);
        value = wanted < value ? wanted : Math.min(wanted, value + RECOVER);
        return value;
    }
}

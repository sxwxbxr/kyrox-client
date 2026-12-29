package com.sxwxbxr.hausclient.core;

public final class TotemPlan {
    public enum Step { NOTHING, WEAR, OFFHAND }

    private TotemPlan() {}

    /** A worn totem is enough. Otherwise fill the worn slot first and use the offhand only when that is not possible. */
    public static Step next(boolean worn, boolean canWear, boolean inOffhand, boolean spare) {
        if (worn) return Step.NOTHING;
        if (canWear) return Step.WEAR;
        return !inOffhand && spare ? Step.OFFHAND : Step.NOTHING;
    }
}

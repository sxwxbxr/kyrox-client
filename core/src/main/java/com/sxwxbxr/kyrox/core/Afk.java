package com.sxwxbxr.kyrox.core;

import java.util.ArrayList;
import java.util.List;

/** Decides about unattended mining: go on, tidy up, stop, or leave the world before it gets deadly. */
public final class Afk {
    /** END: nothing threatens, but the work cannot go on. */
    public enum Action { GO_ON, TRASH, RESTART, END, LEAVE }

    /** What is needed before the start. @param tools a usable tool for every chosen block */
    public record Kit(boolean blocksChosen, boolean tools, boolean weapon, int meals, int bunkerBlocks, int freeSlots, boolean totem) {}

    /**
     * @param losing what the next three seconds cost while the player cannot get away, else 0
     * @param worstHit the two largest hits that can land right now, 0 without an enemy in reach
     * @param overTime loss by poison, wither and fire until the world is left for sure
     * @param sheltered the walls of the bunker are closed and nothing came through them, or it is just on the way there
     * @param totem worn, held or in the inventory @param hadTotem there was one at the start
     * @param air ticks of breath left @param idle ticks without any progress @param restarts attempts since the last progress
     * @param full ticks without a free slot
     */
    public record State(double health, double threshold, double losing, double worstHit, double overTime, boolean sheltered, boolean totem, boolean hadTotem, boolean inLava,
                        int air, int foodLevel, int meals, boolean tools, int freeSlots, int full, int idle, int restarts) {}

    public record Decision(Action action, String reason) {
        static final Decision GO_ON = new Decision(Action.GO_ON, "");
    }

    public static final int MEALS = 8, BUNKER_BLOCKS = 16, FREE_SLOTS = 3;
    public static final String FULL_UP = "Inventory full", NO_WAY = "Baritone is stuck", WEAK = "Health too low";
    private static final int STUCK = 600, ATTEMPTS = 5, FULL = 200, LAST_BREATH = 100, STARVING = 6;

    private Afk() {}

    /** @return what is missing, empty when the start is fine */
    public static List<String> missing(Kit k) {
        List<String> out = new ArrayList<>();
        if (!k.blocksChosen) out.add("Choose blocks under «Mine»");
        if (!k.tools) out.add("A tool for all chosen blocks");
        if (!k.weapon) out.add("A weapon in the hotbar");
        if (k.meals < MEALS) out.add("Food (" + k.meals + " of " + MEALS + ")");
        if (k.bunkerBlocks < BUNKER_BLOCKS) out.add("Shelter blocks (" + k.bunkerBlocks + " of " + BUNKER_BLOCKS + ")");
        if (k.freeSlots < FREE_SLOTS) out.add("Free slots (" + k.freeSlots + " of " + FREE_SLOTS + ")");
        return out;
    }

    /** @param leaves whether danger is a reason to leave the world */
    public static Decision decide(State s, boolean leaves) {
        if (leaves) {
            String danger = danger(s);
            if (danger != null) return new Decision(Action.LEAVE, danger);
        }
        if (!s.tools) return end("Tool almost broken");
        if (s.meals == 0 && s.foodLevel <= STARVING) return end("Out of food");
        if (s.full >= FULL) return end(FULL_UP);
        if (s.idle >= STUCK) return s.restarts >= ATTEMPTS ? end(NO_WAY) : new Decision(Action.RESTART, "");
        return s.freeSlots < FREE_SLOTS ? new Decision(Action.TRASH, "") : Decision.GO_ON;
    }

    private static String danger(State s) {
        if (s.hadTotem && !s.totem) return "Last totem used";
        if (s.inLava) return "Fell into lava";
        if (s.air <= LAST_BREATH) return "Almost out of air";
        if (!s.sheltered && s.health <= s.threshold) return WEAK;
        if (!s.sheltered && s.losing > 0 && s.health - s.losing <= s.threshold) return "Cannot get away and losing health too fast";
        double coming = s.overTime + (s.sheltered ? 0 : s.worstHit);
        if (!s.totem && coming > 0 && s.health <= coming) return "The next hit would be deadly";
        return null;
    }

    private static Decision end(String why) {
        return new Decision(Action.END, why);
    }
}

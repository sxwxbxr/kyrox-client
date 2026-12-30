package com.sxwxbxr.kyrox.core;

import java.util.ArrayList;
import java.util.List;

/** Decides about unattended mining: go on, tidy up, stop, or leave the world before it gets deadly. */
public final class Afk {
    public enum Action { GO_ON, TRASH, RESTART, LEAVE }

    /** What is needed before the start. @param tools a usable tool for every chosen block */
    public record Kit(boolean blocksChosen, boolean tools, boolean weapon, int meals, int bunkerBlocks, int freeSlots, boolean totem) {}

    /**
     * @param losing what the next three seconds cost while the player cannot get away, else 0
     * @param worstHit the two largest hits that can land right now, 0 without an enemy in reach
     * @param overTime loss by poison, wither and fire until the world is left for sure
     * @param sheltered the walls of the bunker are closed and nothing came through them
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
    private static final int STUCK = 600, ATTEMPTS = 3, FULL = 200, LAST_BREATH = 60, STARVING = 6;

    private Afk() {}

    /** @return what is missing, empty when the start is fine */
    public static List<String> missing(Kit k) {
        List<String> out = new ArrayList<>();
        if (!k.blocksChosen) out.add("Blöcke bei «Abbauen» wählen");
        if (!k.tools) out.add("Werkzeug für alle gewählten Blöcke");
        if (!k.weapon) out.add("Waffe in der Hotbar");
        if (k.meals < MEALS) out.add("Essen (" + k.meals + " von " + MEALS + ")");
        if (k.bunkerBlocks < BUNKER_BLOCKS) out.add("Bunkerblöcke (" + k.bunkerBlocks + " von " + BUNKER_BLOCKS + ")");
        if (k.freeSlots < FREE_SLOTS) out.add("freie Plätze (" + k.freeSlots + " von " + FREE_SLOTS + ")");
        return out;
    }

    public static Decision decide(State s) {
        if (s.hadTotem && !s.totem) return leave("Letztes Totem verbraucht");
        if (s.inLava) return leave("In Lava geraten");
        if (s.air <= LAST_BREATH) return leave("Kaum noch Luft");
        if (!s.sheltered && s.health <= s.threshold) return leave("Leben zu niedrig");
        if (!s.sheltered && s.losing > 0 && s.health - s.losing <= s.threshold) return leave("Komme nicht weg und verliere zu schnell Leben");
        double coming = s.overTime + (s.sheltered ? 0 : s.worstHit);
        if (!s.totem && coming > 0 && s.health <= coming) return leave("Nächster Treffer wäre tödlich");
        if (!s.tools) return leave("Werkzeug fast kaputt");
        if (s.meals == 0 && s.foodLevel <= STARVING) return leave("Essen ist aus");
        if (s.full >= FULL) return leave("Inventar voll");
        if (s.idle >= STUCK) return s.restarts >= ATTEMPTS ? leave("Baritone kommt nicht weiter") : new Decision(Action.RESTART, "");
        return s.freeSlots < FREE_SLOTS ? new Decision(Action.TRASH, "") : Decision.GO_ON;
    }

    private static Decision leave(String why) {
        return new Decision(Action.LEAVE, why);
    }
}

package com.sxwxbxr.kyrox.core;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Settings that are rarely needed: folded away under «Advanced» in the menu, stored and used as before. */
public final class Advanced {
    static final Set<String> KEYS = new HashSet<>(Arrays.asList(
            "autofight.schildvorlauf", "autofight.pause", "autofight.traenke", "autofight.weglaufen", "autofight.anzeige", "autofight.reserve", "autofight.deckung",
            "afkmining.trennen",
            "nachschub.stufen", "nachschub.ofen", "nachschub.reserve", "nachschub.suchstart",
            "handy.stopp", "handy.getrennt", "handy.tod", "handy.leben", "handy.voll", "handy.fertig", "handy.ort", "handy.server", "handy.abstand",
            "esp.chunks", "xray.maximal"));

    private Advanced() {}

    public static boolean is(String module, String setting) {
        return KEYS.contains(module + "." + setting);
    }
}

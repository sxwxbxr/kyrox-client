package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.Targets;
import net.minecraft.client.player.LocalPlayer;

/** Lets the test start a run without waiting for a lost fight. */
public final class EscapeProbe {
    private EscapeProbe() {}

    public static void start(LocalPlayer p, boolean across) {
        Escape.across = across;
        Modules.AUTO_FIGHT.escape.reset();
        Modules.AUTO_FIGHT.escape.begin(p, Targets.near(p, 32, false, false, false), 4);
    }

    public static boolean running() {
        return Modules.AUTO_FIGHT.escape.running();
    }
}

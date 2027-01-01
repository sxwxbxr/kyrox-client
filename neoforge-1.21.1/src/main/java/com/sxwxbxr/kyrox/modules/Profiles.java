package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Setting;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.player.LocalPlayer;

/** Keeps several sets of all switches and settings; the key goes to the next one. */
public final class Profiles extends Module {
    private static final int COUNT = 3;
    /** Milliseconds in which the second click overwrites a stored profile. */
    private static final long SURE = 5000;
    private static final String BEFORE = "vorher";

    private final List<Setting.Text> names = new ArrayList<>();
    private int current;

    public Profiles() {
        super(Category.ALLTAG, "profile", "Profiles", true);
        for (int i = 1; i <= COUNT; i++) {
            int n = i;
            names.add(text("name" + n, "Name of profile " + n, ""));
            press("laden" + n, "Load profile " + n, "LOAD", () -> {
                if (exists(n)) load(n);
                else Modules.message(name(n) + " is still empty");
            });
            Setting.Press[] store = new Setting.Press[1];
            long[] asked = {0};
            store[0] = press("speichern" + n, "Save the current settings as profile " + n, "SAVE", () -> {
                long now = System.currentTimeMillis();
                boolean sure = now - asked[0] < SURE;
                if (exists(n) && !sure) {
                    asked[0] = now;
                    store[0].value = "OVERWRITE?";
                    return;
                }
                asked[0] = 0;
                boolean done = Modules.write(Modules.profile(String.valueOf(n)), Modules.store());
                store[0].value = done ? "SAVED" : "ERROR, SEE LOG";
                if (done) current = n;
            });
        }
        press("zurueck", "Undo the last loading", "BACK", () -> {
            if (busy()) return;
            if (!Files.exists(Modules.profile(BEFORE))) Modules.message("No profile was loaded yet");
            else if (Modules.apply(Modules.read(Modules.profile(BEFORE)))) Modules.message("The settings from before the loading are back");
        });
    }

    private static boolean exists(int n) {
        return Files.exists(Modules.profile(String.valueOf(n)));
    }

    private String name(int n) {
        String s = names.get(n - 1).value.trim();
        return s.isEmpty() ? "Profile " + n : "Profile «" + s + "»";
    }

    /** Nobody is there to notice that a profile switched the protection off. */
    private static boolean busy() {
        boolean busy = Modules.AFK_MINING.enabled.value || Modules.HOME.running() || Modules.PROCURE.running();
        if (busy) Modules.message("Profiles can only be loaded when AFK Mining is off and you are home");
        return busy;
    }

    private void load(int n) {
        if (busy()) return;
        var stored = Modules.read(Modules.profile(String.valueOf(n)));
        // Without the way back nothing is replaced.
        if (!stored.isEmpty() && !Modules.write(Modules.profile(BEFORE), Modules.store())) {
            Modules.message("Cannot back up the current settings, nothing loaded");
            return;
        }
        if (Modules.apply(stored)) current = n;
        Modules.message(name(n) + (stored.isEmpty() ? " cannot be read, see log" : " loaded"));
    }

    @Override protected void run(LocalPlayer p) {
        for (int i = 1; i <= COUNT; i++) {
            int n = (current + i - 1) % COUNT + 1;
            if (!exists(n)) continue;
            load(n);
            return;
        }
        Modules.message("No profile saved yet");
    }
}

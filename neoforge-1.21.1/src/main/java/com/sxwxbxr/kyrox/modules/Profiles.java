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
        super(Category.ALLTAG, "profile", "Profile", true);
        for (int i = 1; i <= COUNT; i++) {
            int n = i;
            names.add(text("name" + n, "Profil " + n + ", Name", ""));
            press("laden" + n, "Profil " + n + " laden", "LADEN", () -> {
                if (exists(n)) load(n);
                else Modules.message(name(n) + " ist noch leer");
            });
            Setting.Press[] store = new Setting.Press[1];
            long[] asked = {0};
            store[0] = press("speichern" + n, "Jetzige Einstellungen als Profil " + n, "SPEICHERN", () -> {
                long now = System.currentTimeMillis();
                boolean sure = now - asked[0] < SURE;
                if (exists(n) && !sure) {
                    asked[0] = now;
                    store[0].value = "ÜBERSCHREIBEN?";
                    return;
                }
                asked[0] = 0;
                boolean done = Modules.write(Modules.profile(String.valueOf(n)), Modules.store());
                store[0].value = done ? "GESPEICHERT" : "FEHLER, SIEHE LOG";
                if (done) current = n;
            });
        }
        press("zurueck", "Letztes Laden rückgängig machen", "ZURÜCK", () -> {
            if (busy()) return;
            if (!Files.exists(Modules.profile(BEFORE))) Modules.message("Es wurde noch kein Profil geladen");
            else if (Modules.apply(Modules.read(Modules.profile(BEFORE)))) Modules.message("Einstellungen von vor dem Laden sind zurück");
        });
    }

    private static boolean exists(int n) {
        return Files.exists(Modules.profile(String.valueOf(n)));
    }

    private String name(int n) {
        String s = names.get(n - 1).value.trim();
        return s.isEmpty() ? "Profil " + n : "Profil «" + s + "»";
    }

    /** Nobody is there to notice that a profile switched the protection off. */
    private static boolean busy() {
        boolean busy = Modules.AFK_MINING.enabled.value || Modules.HOME.running() || Modules.PROCURE.running();
        if (busy) Modules.message("Profile lassen sich erst laden, wenn AFK-Mining aus und die Figur daheim ist");
        return busy;
    }

    private void load(int n) {
        if (busy()) return;
        var stored = Modules.read(Modules.profile(String.valueOf(n)));
        // Without the way back nothing is replaced.
        if (!stored.isEmpty() && !Modules.write(Modules.profile(BEFORE), Modules.store())) {
            Modules.message("Kann die jetzigen Einstellungen nicht sichern, nichts geladen");
            return;
        }
        if (Modules.apply(stored)) current = n;
        Modules.message(name(n) + (stored.isEmpty() ? " ist nicht lesbar, siehe Log" : " geladen"));
    }

    @Override protected void run(LocalPlayer p) {
        for (int i = 1; i <= COUNT; i++) {
            int n = (current + i - 1) % COUNT + 1;
            if (!exists(n)) continue;
            load(n);
            return;
        }
        Modules.message("Noch kein Profil gespeichert");
    }
}

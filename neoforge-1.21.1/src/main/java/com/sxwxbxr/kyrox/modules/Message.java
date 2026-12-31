package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Notes;
import com.sxwxbxr.kyrox.core.Phone;
import com.sxwxbxr.kyrox.core.Setting;
import java.time.Instant;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Tells the phone what happens during AFK mining. */
public final class Message extends Module {
    private final Setting.Text address = text("adresse", "Adresse (Discord-Webhook oder ntfy)", "");
    private final Setting.Text user = text("nutzer", "Discord-Nutzer-ID für Erwähnung", "");
    private final Setting.Press test = press("test", "Testnachricht", "SENDEN", this::test);
    private final Map<Phone.Event, Setting.Bool> wanted = new EnumMap<>(Phone.Event.class);
    private final Setting.Bool where, server;

    private final Phone phone = new Phone();
    /** Known until after the connection is gone. */
    private String place = "", host = "", health = "", used = "";
    private long since;
    private int mined, kills;
    /** Hit by the mod and still alive. */
    private final Set<LivingEntity> hit = new HashSet<>();
    private LocalPlayer me;

    public Message() {
        super(Category.BARITONE, "handy", "Handy-Nachricht");
        address.secret = true;
        wanted.put(Phone.Event.STOPPED, bool("stopp", "AFK-Mining gestoppt oder eingemauert", true));
        wanted.put(Phone.Event.DISCONNECTED, bool("getrennt", "Vom Server getrennt oder Welt verlassen", true));
        wanted.put(Phone.Event.DEATH, bool("tod", "Gestorben", true));
        wanted.put(Phone.Event.LOW, bool("leben", "Wenig Leben", true));
        wanted.put(Phone.Event.FULL, bool("voll", "Inventar voll", true));
        wanted.put(Phone.Event.DONE, bool("fertig", "Nichts mehr abzubauen", true));
        where = bool("ort", "Koordinaten mitschicken", false);
        server = bool("server", "Servername mitschicken", false);
        where.byHand = server.byHand = true;
    }

    /** A new run: everything that is counted starts again. */
    void begin() {
        since = System.currentTimeMillis();
        mined = kills = 0;
        hit.clear();
    }

    /** A block the player has broken. */
    public void mined(String block) {
        if (Modules.AFK_MINING.enabled.value && Modules.MINE.wants(block)) mined++;
    }

    public void hit(LivingEntity target) {
        if (Modules.AFK_MINING.enabled.value) hit.add(target);
    }

    @Override protected void tick(LocalPlayer p) {
        look(p);
        hit.removeIf(e -> {
            if (e.isDeadOrDying()) kills++;
            return e.isDeadOrDying() || e.isRemoved();
        });
    }

    private void look(LocalPlayer p) {
        me = p;
        place = p.blockPosition().toShortString();
        host = MC.getCurrentServer() == null ? "" : MC.getCurrentServer().name;
        health = Math.round(p.getHealth()) + " von " + Math.round(p.getMaxHealth());
        used = p.getInventory().items.stream().filter(s -> !s.isEmpty()).count() + " von 36 Plätzen";
    }

    private void test() {
        test.value = "SENDET";
        Phone.send(address.value, user.value, new Phone.Note("Testnachricht", "Kyrox ist verbunden", "So sehen deine Nachrichten aus.", Phone.BLUE, Map.of(), version(), Instant.now()), r -> test.value = r);
    }

    private static String version() {
        return Notes.all().get(0).title();
    }

    /** How long this run has lasted, in words for a sentence. */
    private String time() {
        long minutes = (System.currentTimeMillis() - since) / 60000;
        return minutes + (minutes == 1 ? " Minute" : " Minuten");
    }

    /** Who hit last, or null. */
    String attacker() {
        var last = me == null ? null : me.getLastDamageSource();
        return last == null || last.getEntity() == null || last.getEntity() == me ? null : last.getEntity().getDisplayName().getString();
    }

    /** Also from outside a world. @param brief for the notification, with # for the time */
    void tell(Phone.Event event, String brief, String title, String text) {
        if (!enabled.value || !wanted.get(event).value || !phone.due(event, System.currentTimeMillis())) return;
        // The last look is a tick old, and the hit came since.
        if (MC.player != null) look(MC.player);
        Map<String, String> facts = new LinkedHashMap<>();
        boolean dead = event == Phone.Event.DEATH, done = event == Phone.Event.DONE;
        if (!dead && !done && !health.isEmpty()) facts.put("Leben", health);
        facts.put("Laufzeit", time());
        facts.put("Abgebaut", mined + (mined == 1 ? " Block" : " Blöcke"));
        if (dead) facts.put("Gegner besiegt", String.valueOf(kills));
        if (done && !used.isEmpty()) facts.put("Inventar", used);
        String more = (where.value && !place.isEmpty() ? " Bei " + place + "." : "") + (server.value && !host.isEmpty() ? " Server: " + host + "." : "");
        String line = brief.replace("#", time());
        Kyrox.LOG.info("Phone message {}: {} | {} {}", event, line, text, facts);
        Phone.send(address.value, user.value, new Phone.Note(line, title, text + more, event.color, facts, version(), Instant.now()), r -> Kyrox.LOG.info("Phone message {}: {}", event, r));
    }
}

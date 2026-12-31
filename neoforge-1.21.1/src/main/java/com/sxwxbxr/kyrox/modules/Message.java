package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.Kyrox;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.core.Phone;
import com.sxwxbxr.kyrox.core.Setting;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.player.LocalPlayer;

/** Tells the phone what happens during AFK mining. */
public final class Message extends Module {
    private final Setting.Text address = text("adresse", "Adresse (Discord-Webhook oder ntfy)", "");
    private final Setting.Text user = text("nutzer", "Discord-Nutzer-ID für Erwähnung", "");
    private final Setting.Press test = press("test", "Testnachricht", "SENDEN", this::test);
    private final Map<Phone.Event, Setting.Bool> wanted = new EnumMap<>(Phone.Event.class);
    private final Setting.Bool where, server;

    private final Phone phone = new Phone();
    /** Known until after the connection is gone. */
    private String place = "", host = "";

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
    }

    @Override protected void tick(LocalPlayer p) {
        place = p.blockPosition().toShortString();
        host = MC.getCurrentServer() == null ? "" : MC.getCurrentServer().name;
    }

    private void test() {
        test.value = "SENDET";
        Phone.send(address.value, user.value, "Kyrox: Testnachricht", r -> test.value = r);
    }

    /** Also from outside a world. */
    void tell(Phone.Event event, String text) {
        if (!enabled.value || !wanted.get(event).value || !phone.due(event, System.currentTimeMillis())) return;
        String more = (where.value && !place.isEmpty() ? " Bei " + place + "." : "") + (server.value && !host.isEmpty() ? " Server: " + host + "." : "");
        Phone.send(address.value, user.value, "Kyrox: " + text + more, r -> Kyrox.LOG.info("Phone message about {}: {}", event, r));
    }
}

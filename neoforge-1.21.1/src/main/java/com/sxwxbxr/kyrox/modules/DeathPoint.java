package com.sxwxbxr.kyrox.modules;

import com.sxwxbxr.kyrox.BaritoneLink;
import com.sxwxbxr.kyrox.Module;
import com.sxwxbxr.kyrox.Modules;
import com.sxwxbxr.kyrox.core.Setting;
import com.sxwxbxr.kyrox.core.Zone;
import java.util.function.Consumer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.GlobalPos;

/** Remembers where the player died, per world. */
public final class DeathPoint extends Module {
    private static final int KEPT = 5;

    private final Setting.Bool map = bool("karte", "Set a waypoint in JourneyMap", true);
    private final Setting.Places places = places("orte", "Last deaths, the newest first", this::go);
    /** Sets a waypoint, when JourneyMap is there. */
    private Consumer<GlobalPos> waypoint;

    public DeathPoint() {
        super(Category.ALLTAG, "todespunkt", "Death Point");
        places.perWorld = true;
        places.own = false;
        places.none = "None noted yet";
    }

    public void waypoint(Consumer<GlobalPos> waypoint) {
        this.waypoint = waypoint;
    }

    /** The server sends the place with every respawn and login, so an immediate respawn is not missed. */
    @Override protected void tick(LocalPlayer p) {
        GlobalPos died = p.getLastDeathLocation().orElse(null);
        if (died == null) return;
        String at = new Zone.Spot(died.pos().getX(), died.pos().getY(), died.pos().getZ(), died.dimension().location().getPath()).toString();
        if (!places.value.isEmpty() && places.value.get(0).equals(at)) return;
        places.add(at);
        while (places.value.size() > KEPT) places.value.remove(KEPT);
        Modules.save();
        if (map.value && waypoint != null) waypoint.accept(died);
        Modules.message("Death point noted: " + at);
    }

    private void go(String place) {
        Zone.Spot at = Zone.Spot.read(place);
        if (!BaritoneLink.loaded()) Modules.message("Baritone is not installed");
        else if (Modules.AFK_MINING.enabled.value || Modules.HOME.running()) Modules.message("Turn off AFK Mining first");
        else if (at == null || !at.dimension().equals(MC.level.dimension().location().getPath())) Modules.message("This death point lies in another dimension");
        else {
            BaritoneLink.go(at.x(), at.y(), at.z());
            Modules.message("On the way to the death point at " + place);
        }
    }
}
